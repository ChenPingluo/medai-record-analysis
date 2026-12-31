package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.dto.analysis.TriggerAnalysisReq;
import com.medai.dto.analysis.TriggerAnalysisVO;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;
import com.medai.entity.SysUser;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.DeepSeekClientService;
import com.medai.service.QcEvaluateService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 智能分析短事务辅助 Bean（避免 Spring 同类内部自调用导致 @Transactional 失效）。
 *
 * <p>严格分离三段式事务边界：短事务 A（prepareAnalysis）→ 非事务外部 HTTP 调用 →
 * 短事务 B（saveAnalysisResult）；异常时通过 REQUIRES_NEW 独立事务回滚病历状态为 FAILED。
 * 所有写阶段均校验并锁定病历当前最新版本，禁止历史版本分析覆盖当前指针与状态。</p>
 */
@Slf4j
@Component
public class AnalysisTxHelper {

    private static final Set<String> VALID_RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH");

    private final MedicalRecordVersionMapper medicalRecordVersionMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final AnalysisReportMapper analysisReportMapper;
    private final SysUserMapper sysUserMapper;
    private final AiModelConfigResolver modelConfigResolver;
    private final QcEvaluateService qcEvaluateService;
    private final ObjectMapper objectMapper;

    /**
     * 构造短事务辅助组件。
     */
    public AnalysisTxHelper(MedicalRecordVersionMapper medicalRecordVersionMapper,
                            MedicalRecordMapper medicalRecordMapper,
                            PatientInfoMapper patientInfoMapper,
                            AnalysisReportMapper analysisReportMapper,
                            SysUserMapper sysUserMapper,
                            AiModelConfigResolver modelConfigResolver,
                            QcEvaluateService qcEvaluateService,
                            ObjectMapper objectMapper) {
        this.medicalRecordVersionMapper = medicalRecordVersionMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.analysisReportMapper = analysisReportMapper;
        this.sysUserMapper = sysUserMapper;
        this.modelConfigResolver = modelConfigResolver;
        this.qcEvaluateService = qcEvaluateService;
        this.objectMapper = objectMapper;
    }

    /**
     * 短事务 A：归属校验、当前版本校验、模板选择、重复分析检测（409）与乐观抢占置 ANALYZING。
     *
     * <p>严格按 sys_user → patient_info → medical_record 顺序加行锁，锁后复核账号启用状态、关联患者未变与最新归属权。</p>
     *
     * @param versionId 目标病历版本 ID
     * @param req       触发请求（含 confirmed 与可选 templateId）
     * @return 分析上下文（病历、版本、患者、模板）
     */
    @Transactional(rollbackFor = Exception.class)
    public AnalysisContext prepareAnalysis(Long versionId, TriggerAnalysisReq req) {
        MedicalRecordVersion version = medicalRecordVersionMapper.selectById(versionId);
        if (version == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历版本不存在");
        }
        MedicalRecord initialRecord = medicalRecordMapper.selectById(version.getRecordId());
        if (initialRecord == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }

        // 严格按 sys_user → patient_info → medical_record 顺序加锁，防止交接/停用并发死锁与越权抢占
        Long currentUserId = UserContext.getUserId();
        String effectiveRole = UserContext.getRole();
        if (currentUserId != null) {
            SysUser dbUser = sysUserMapper.selectByIdForUpdate(currentUserId);
            if (dbUser == null || Integer.valueOf(0).equals(dbUser.getStatus())) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在，请重新登录");
            }
            effectiveRole = dbUser.getRole();
        }

        Long initialPatientId = initialRecord.getPatientId();
        PatientInfo patient = initialPatientId != null
                ? patientInfoMapper.selectByIdForUpdate(initialPatientId) : null;
        if (initialPatientId != null && patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联患者不存在或已删除");
        }

        MedicalRecord record = medicalRecordMapper.selectByIdForUpdate(initialRecord.getId());
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        if (!Objects.equals(initialPatientId, record.getPatientId())) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历关联患者已变更，请刷新后重试");
        }
        checkOwnership(record, effectiveRole, currentUserId);

        if (record.getCurrentVersionId() == null || !Objects.equals(record.getCurrentVersionId(), version.getId())) {
            throw new BusinessException(ErrorCode.CONFLICT, "仅支持对病历当前最新版本发起分析，请切换至最新版本");
        }
        if ("ANALYZING".equals(record.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "该病历正在分析中，请勿重复提交");
        }

        PromptTemplate template = modelConfigResolver.resolveActiveTemplate(req != null ? req.getTemplateId() : null);

        Long existingCount = analysisReportMapper.selectCount(new LambdaQueryWrapper<AnalysisReport>()
                .eq(AnalysisReport::getVersionId, versionId)
                .in(AnalysisReport::getStatus, List.of("PENDING_REVIEW", "REVIEWED")));
        boolean confirmed = req != null && Boolean.TRUE.equals(req.getConfirmed());
        if (existingCount != null && existingCount > 0 && !confirmed) {
            throw new BusinessException(ErrorCode.CONFLICT, "该版本已存在分析报告，是否确认重新分析？");
        }

        int rows = medicalRecordMapper.update(null, new UpdateWrapper<MedicalRecord>()
                .eq("id", record.getId())
                .eq("current_version_id", version.getId())
                .ne("status", "ANALYZING")
                .set("status", "ANALYZING"));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历版本或状态已变更，请刷新后重试");
        }

        if (patient == null) {
            patient = new PatientInfo();
        }
        return new AnalysisContext(record, version, patient, template);
    }

    /**
     * 短事务 B：校验版本未变且仍处 ANALYZING 后，旧待复核报告置 SUPERSEDED、保存新报告、调用质控公共服务、更新病历状态为 PENDING_REVIEW。
     *
     * <p>写前按 sys_user → patient_info → medical_record 顺序加锁，拒绝停用前请求或归属异常请求落库。</p>
     *
     * @param ctx         短事务 A 返回的分析上下文
     * @param aiResult    DeepSeek 调用结果（含来源与模型名）
     * @param payload     已完成原文三级匹配的载荷
     * @param startMillis 分析整体开始时间戳（毫秒）
     * @return 触发分析响应 VO
     */
    @Transactional(rollbackFor = Exception.class)
    public TriggerAnalysisVO saveAnalysisResult(AnalysisContext ctx, DeepSeekClientService.DeepSeekResult aiResult,
                                                AiAnalysisPayload payload, long startMillis) {
        // 先做严格风险枚举校验，非法响应绝不写入数据库也不替换旧报告
        String riskLevel = requireValidRiskLevel(payload.getRiskLevel());

        Long recordId = ctx.getRecord().getId();
        Long versionId = ctx.getVersion().getId();
        MedicalRecord initialRecord = medicalRecordMapper.selectById(recordId);
        if (initialRecord == null || initialRecord.getPatientId() == null) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "病历已删除或关联患者异常，本次分析结果已丢弃，请刷新后重试");
        }
        Long initialPatientId = initialRecord.getPatientId();

        // 严格按 sys_user → patient_info → medical_record 顺序加锁
        Long uid = UserContext.getUserId();
        String effectiveRole = UserContext.getRole();
        if (uid != null) {
            SysUser dbUser = sysUserMapper.selectByIdForUpdate(uid);
            if (dbUser == null || Integer.valueOf(0).equals(dbUser.getStatus())) {
                throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在，本次分析结果已丢弃");
            }
            effectiveRole = dbUser.getRole();
        }

        PatientInfo lockedPatient = patientInfoMapper.selectByIdForUpdate(initialPatientId);
        if (lockedPatient == null) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "关联患者已删除或不存在，本次分析结果已丢弃，请刷新后重试");
        }

        MedicalRecord lockedRecord = medicalRecordMapper.selectByIdForUpdate(recordId);
        if (lockedRecord == null) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "病历版本或状态已变更，本次分析结果已丢弃，请基于最新版本重新分析");
        }
        if (!Objects.equals(initialPatientId, lockedRecord.getPatientId())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "病历关联患者已变更，本次分析结果已丢弃，请刷新后重试");
        }
        checkOwnership(lockedRecord, effectiveRole, uid);
        if (!Objects.equals(lockedRecord.getCurrentVersionId(), versionId)
                || !"ANALYZING".equals(lockedRecord.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "病历版本或状态已变更，本次分析结果已丢弃，请基于最新版本重新分析");
        }

        // 1. 校验通过后，再将同一病历下旧待复核报告置为已替代，保留已归档报告
        analysisReportMapper.update(null, new UpdateWrapper<AnalysisReport>()
                .eq("record_id", recordId)
                .eq("status", "PENDING_REVIEW")
                .set("status", "SUPERSEDED")
                .set("updated_at", LocalDateTime.now()));

        // 2. 构造并持久化新报告
        AnalysisReport report = new AnalysisReport();
        report.setRecordId(recordId);
        report.setVersionId(versionId);
        report.setTemplateId(ctx.getTemplate() != null ? ctx.getTemplate().getId() : null);
        report.setSource(StringUtils.hasText(aiResult.source()) ? aiResult.source() : "REAL");
        report.setModelName(StringUtils.hasText(aiResult.modelName())
                ? (aiResult.modelName().length() > 50 ? aiResult.modelName().substring(0, 50) : aiResult.modelName())
                : "deepseek-chat");
        report.setStatus("PENDING_REVIEW");
        report.setRiskLevel(riskLevel);
        String riskReason = payload.getRiskReason();
        report.setRiskReason(riskReason != null && riskReason.length() > 480 ? riskReason.substring(0, 480) : riskReason);
        report.setSummary(StringUtils.hasText(payload.getSummary())
                ? payload.getSummary() : "AI 分析完成（未返回摘要，请查看结构化详情）");
        report.setStructuredJson(toJson(payload.getStructured()));
        report.setDiagnosisJson(toJson(payload.getDiagnoses()));
        report.setSuggestionsJson(toJson(payload.getSuggestions()));
        String rawResp = aiResult.rawResponse();
        report.setRawAiResponse(rawResp != null && rawResp.length() > 60000 ? rawResp.substring(0, 60000) : rawResp);
        report.setDurationMs((int) Math.max(0L, System.currentTimeMillis() - startMillis));
        report.setCreatedBy(uid != null ? uid : (lockedRecord.getDoctorId() != null ? lockedRecord.getDoctorId() : 1L));
        report.setCreatedAt(LocalDateTime.now());
        report.setUpdatedAt(LocalDateTime.now());
        analysisReportMapper.insert(report);

        // 3. 调用跨模块质控公共服务（D 实现 RULE+AI 合并与评分）
        // 评分字段非空，质控缺失时必须回滚，不能让建表默认值成为本次报告的评分。
        int score;
        try {
            QcEvaluateService.QcEvaluateResult result =
                    qcEvaluateService.evaluateAndSave(lockedPatient, ctx.getVersion(), report, payload);
            if (result == null || result.issues() == null) {
                throw new IllegalStateException("缺少质控结果");
            }
            score = Math.max(0, Math.min(100, result.score()));
        } catch (Exception qe) {
            log.error("质控评估失败，回滚本次报告 recordId={}", recordId, qe);
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "质控评估失败，本次报告未保存，请重试");
        }
        report.setQcSummaryScore(score);
        analysisReportMapper.updateById(report);

        // 4. 条件更新病历主表最新报告指针与状态（任一条件不符回滚整次保存）
        int updated = medicalRecordMapper.update(null, new UpdateWrapper<MedicalRecord>()
                .eq("id", recordId)
                .eq("current_version_id", versionId)
                .eq("status", "ANALYZING")
                .set("status", "PENDING_REVIEW")
                .set("latest_report_id", report.getId())
                .set("latest_risk_level", riskLevel)
                .set("updated_at", LocalDateTime.now()));
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历版本或状态已变更，本次分析结果已回滚");
        }

        return new TriggerAnalysisVO(
                report.getId(),
                recordId,
                versionId,
                "PENDING_REVIEW",
                riskLevel,
                score,
                report.getSummary(),
                report.getSource(),
                report.getModelName(),
                report.getDurationMs()
        );
    }

    /**
     * 独立事务回滚病历状态：仅当仍为同一当前版本且处于 ANALYZING 时置为 FAILED（避免迟到失败覆盖新版本）。
     *
     * @param recordId  病历 ID
     * @param versionId 本次分析对应的版本 ID
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void markAnalysisFailed(Long recordId, Long versionId) {
        if (recordId == null || versionId == null) {
            return;
        }
        medicalRecordMapper.update(null, new UpdateWrapper<MedicalRecord>()
                .eq("id", recordId)
                .eq("current_version_id", versionId)
                .eq("status", "ANALYZING")
                .set("status", "FAILED")
                .set("updated_at", LocalDateTime.now()));
    }

    /** 基于锁后角色与当前用户 ID 校验病历归属权（越权抛 403）。 */
    private void checkOwnership(MedicalRecord record, String role, Long currentUserId) {
        if (!"ADMIN".equals(role) && (record.getDoctorId() == null || !record.getDoctorId().equals(currentUserId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
    }

    /** 严格校验风险等级：缺失或非法直接判为 502 结构错误，禁止静默归为 MEDIUM。 */
    private String requireValidRiskLevel(String riskLevel) {
        if (!StringUtils.hasText(riskLevel)) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回内容缺失风险等级（riskLevel），请重试");
        }
        String upper = riskLevel.trim().toUpperCase(Locale.ROOT);
        if (!VALID_RISK_LEVELS.contains(upper)) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回风险等级非法（仅允许 LOW/MEDIUM/HIGH），请重试");
        }
        return upper;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? java.util.Collections.emptyMap() : value);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI 分析结果 JSON 序列化失败，请重试");
        }
    }

    /**
     * 短事务 A 产出的分析上下文载体。
     */
    @Data
    public static class AnalysisContext {
        private final MedicalRecord record;
        private final MedicalRecordVersion version;
        private final PatientInfo patient;
        private final PromptTemplate template;
    }
}
