package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.util.TextMatchUtil;
import com.medai.config.DeepSeekProperties;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.dto.analysis.AnalysisReportDetailVO;
import com.medai.dto.analysis.ModelInputPreviewVO;
import com.medai.dto.analysis.TriggerAnalysisReq;
import com.medai.dto.analysis.TriggerAnalysisVO;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;
import com.medai.entity.QcIssue;
import com.medai.entity.SysUser;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.QcIssueMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.AnalysisService;
import com.medai.service.DeepSeekClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * DeepSeek 智能分析与报告详情服务实现。
 *
 * <p>核心约束：triggerAnalysis 严禁加 @Transactional，确保 DeepSeek HTTP 调用在数据库事务之外执行。</p>
 */
@Slf4j
@Service
public class AnalysisServiceImpl implements AnalysisService {

    private final AnalysisTxHelper analysisTxHelper;
    private final DeepSeekClientService deepSeekClientService;
    private final AiModelConfigResolver modelConfigResolver;
    private final DeepSeekProperties deepSeekProperties;
    private final AnalysisReportMapper analysisReportMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final MedicalRecordVersionMapper medicalRecordVersionMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final QcIssueMapper qcIssueMapper;
    private final SysUserMapper sysUserMapper;
    private final ObjectMapper objectMapper;

    /**
     * 构造分析服务实现。
     */
    public AnalysisServiceImpl(AnalysisTxHelper analysisTxHelper,
                               DeepSeekClientService deepSeekClientService,
                               AiModelConfigResolver modelConfigResolver,
                               DeepSeekProperties deepSeekProperties,
                               AnalysisReportMapper analysisReportMapper,
                               MedicalRecordMapper medicalRecordMapper,
                               MedicalRecordVersionMapper medicalRecordVersionMapper,
                               PatientInfoMapper patientInfoMapper,
                               QcIssueMapper qcIssueMapper,
                               SysUserMapper sysUserMapper,
                               ObjectMapper objectMapper) {
        this.analysisTxHelper = analysisTxHelper;
        this.deepSeekClientService = deepSeekClientService;
        this.modelConfigResolver = modelConfigResolver;
        this.deepSeekProperties = deepSeekProperties;
        this.analysisReportMapper = analysisReportMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.medicalRecordVersionMapper = medicalRecordVersionMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.qcIssueMapper = qcIssueMapper;
        this.sysUserMapper = sysUserMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 触发智能分析（三段式事务编排：短事务 A 校验抢占 → 事务外调 DeepSeek → 短事务 B 落库，失败独立事务置 FAILED）。
     */
    @Override
    public TriggerAnalysisVO triggerAnalysis(Long versionId, TriggerAnalysisReq req) {
        TriggerAnalysisReq safeReq = req != null ? req : new TriggerAnalysisReq();
        AnalysisTxHelper.AnalysisContext ctx = analysisTxHelper.prepareAnalysis(versionId, safeReq);
        long startMillis = System.currentTimeMillis();
        try {
            // 非事务阶段：外部 AI HTTP 调用与原文三级匹配
            DeepSeekClientService.DeepSeekResult aiResult = deepSeekClientService.analyze(
                    ctx.getPatient(), ctx.getRecord(), ctx.getVersion(), ctx.getTemplate());
            if (aiResult == null || aiResult.payload() == null) {
                throw new BusinessException(ErrorCode.AI_ERROR, "AI分析返回为空，请稍后重试");
            }
            AiAnalysisPayload payload = aiResult.payload();
            DeepSeekClientServiceImpl.normalizePayload(payload);
            TextMatchUtil.fillEvidence(ctx.getVersion().getRawContent(), payload);

            // 短事务 B：保存报告与质控结果
            return analysisTxHelper.saveAnalysisResult(ctx, aiResult, payload, startMillis);
        } catch (Exception e) {
            // 独立事务将仍为同一当前版本且处于 ANALYZING 的病历状态回滚为 FAILED
            try {
                analysisTxHelper.markAnalysisFailed(ctx.getRecord().getId(), ctx.getVersion().getId());
            } catch (Exception markEx) {
                log.error("病历状态回滚为 FAILED 失败 recordId={}, versionId={}",
                        ctx.getRecord().getId(), ctx.getVersion().getId(), markEx);
            }
            if (e instanceof BusinessException be) {
                throw be;
            }
            log.error("智能分析执行异常 versionId={}", versionId, e);
            throw new BusinessException(ErrorCode.AI_ERROR,
                    "智能分析失败：" + (StringUtils.hasText(e.getMessage()) ? e.getMessage() : "服务内部异常"));
        }
    }

    /**
     * 预览指定版本即将外发给模型的脱敏文本及生效模型来源（严格执行归属权限隔离）。
     */
    @Override
    public ModelInputPreviewVO previewModelInput(Long versionId, Long templateId) {
        MedicalRecordVersion version = versionId != null ? medicalRecordVersionMapper.selectById(versionId) : null;
        if (version == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历版本不存在");
        }
        MedicalRecord record = medicalRecordMapper.selectById(version.getRecordId());
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        Long currentUserId = UserContext.getUserId();
        if (!UserContext.isAdmin() && (record.getDoctorId() == null || !record.getDoctorId().equals(currentUserId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
        PatientInfo patient = record.getPatientId() != null ? patientInfoMapper.selectById(record.getPatientId()) : null;
        PromptTemplate template = modelConfigResolver.resolveActiveTemplate(templateId);
        AiModelConfigResolver.EffectiveModel effective = modelConfigResolver.resolveEffectiveModel(template);
        ModelInputBuilder.BuiltInput built = ModelInputBuilder.buildAnalysisUserMessage(patient, record, version);

        return new ModelInputPreviewVO(
                record.getId(),
                version.getId(),
                version.getVersionNo(),
                deepSeekProperties.isMockEnabled(),
                effective.modelName(),
                effective.source(),
                effective.sourceLabel(),
                effective.templateName(),
                AiModelConfigResolver.PRECEDENCE_RULE,
                built.redactedCount(),
                built.redactions(),
                built.text()
        );
    }

    /**
     * 查询报告完整详情（校验病历归属权限，JSON 字段容错反序列化，质控项按严重度排序）。
     */
    @Override
    public AnalysisReportDetailVO getReportDetail(Long reportId) {
        AnalysisReport report = analysisReportMapper.selectById(reportId);
        if (report == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分析报告不存在");
        }
        MedicalRecord record = medicalRecordMapper.selectById(report.getRecordId());
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        Long currentUserId = UserContext.getUserId();
        if (!UserContext.isAdmin() && (record.getDoctorId() == null || !record.getDoctorId().equals(currentUserId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }

        MedicalRecordVersion version = report.getVersionId() != null
                ? medicalRecordVersionMapper.selectById(report.getVersionId()) : null;

        AnalysisReportDetailVO vo = new AnalysisReportDetailVO();
        vo.setReportId(report.getId());
        vo.setRecordId(record.getId());
        vo.setRecordNo(record.getRecordNo());
        vo.setRecordTitle(record.getTitle());
        vo.setVersionId(report.getVersionId());
        vo.setVersionNo(version != null ? version.getVersionNo() : null);
        vo.setRawContent(version != null ? version.getRawContent() : "");

        PatientInfo patient = record.getPatientId() != null
                ? patientInfoMapper.selectById(record.getPatientId()) : null;
        if (patient != null) {
            AnalysisReportDetailVO.PatientBrief brief = new AnalysisReportDetailVO.PatientBrief();
            brief.setId(patient.getId());
            brief.setName(patient.getName());
            brief.setGender(patient.getGender());
            brief.setAge(patient.getAge());
            brief.setAllergyHistory(patient.getAllergyHistory());
            brief.setPastHistory(patient.getPastHistory());
            vo.setPatient(brief);
        }

        vo.setSource(report.getSource());
        vo.setModelName(report.getModelName());
        vo.setStatus(report.getStatus());
        vo.setRiskLevel(report.getRiskLevel());
        vo.setRiskReason(report.getRiskReason());
        vo.setSummary(report.getSummary());
        vo.setStructured(parseStructured(report.getStructuredJson()));
        vo.setDiagnoses(parseDiagnoses(report.getDiagnosisJson()));
        vo.setSuggestions(parseSuggestions(report.getSuggestionsJson()));
        vo.setQcSummaryScore(AnalysisReportMetrics.score(report));
        vo.setQcIssues(loadSortedQcIssues(reportId));

        vo.setRevisedStructured(parseRevised(report.getRevisedStructuredJson()));
        vo.setDoctorComment(report.getDoctorComment());
        vo.setReviewedBy(report.getReviewedBy());
        if (report.getReviewedBy() != null) {
            SysUser reviewer = sysUserMapper.selectById(report.getReviewedBy());
            vo.setReviewedByName(reviewer != null ? reviewer.getRealName() : null);
        }
        vo.setReviewedAt(report.getReviewedAt());
        vo.setDurationMs(AnalysisReportMetrics.duration(report));
        vo.setCreatedAt(report.getCreatedAt());
        return vo;
    }

    /** 反序列化结构化信息，脏 JSON 时返回非 null 空结构兜底。 */
    private AiAnalysisPayload.StructuredInfo parseStructured(String json) {
        AiAnalysisPayload.StructuredInfo info = null;
        if (StringUtils.hasText(json)) {
            try {
                info = objectMapper.readValue(json, AiAnalysisPayload.StructuredInfo.class);
            } catch (Exception e) {
                log.warn("structured_json 反序列化失败，使用空结构兜底: {}", e.getMessage());
            }
        }
        if (info == null) {
            info = new AiAnalysisPayload.StructuredInfo();
        }
        if (info.getChiefComplaint() == null) {
            info.setChiefComplaint(defaultEvidence("未提及"));
        }
        if (info.getAllergyHistory() == null) {
            info.setAllergyHistory(defaultEvidence("未提及"));
        }
        if (info.getSymptoms() == null) {
            info.setSymptoms(new ArrayList<>());
        }
        if (info.getPastHistory() == null) {
            info.setPastHistory(new ArrayList<>());
        }
        if (info.getAbnormalIndicators() == null) {
            info.setAbnormalIndicators(new ArrayList<>());
        }
        fillDefaultOffsets(info);
        return info;
    }

    /** 反序列化疑似诊断列表，null 兜底空列表。 */
    private List<AiAnalysisPayload.DiagnosisItem> parseDiagnoses(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<AiAnalysisPayload.DiagnosisItem> list =
                    objectMapper.readValue(json, new TypeReference<List<AiAnalysisPayload.DiagnosisItem>>() {});
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            log.warn("diagnosis_json 反序列化失败，返回空列表: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    /** 反序列化临床建议，null 兜底非空列表对象。 */
    private AiAnalysisPayload.ClinicalSuggestions parseSuggestions(String json) {
        AiAnalysisPayload.ClinicalSuggestions s = null;
        if (StringUtils.hasText(json)) {
            try {
                s = objectMapper.readValue(json, AiAnalysisPayload.ClinicalSuggestions.class);
            } catch (Exception e) {
                log.warn("suggestions_json 反序列化失败，返回空建议: {}", e.getMessage());
            }
        }
        if (s == null) {
            s = new AiAnalysisPayload.ClinicalSuggestions();
        }
        if (s.getFurtherExams() == null) {
            s.setFurtherExams(new ArrayList<>());
        }
        if (s.getMedicationNotes() == null) {
            s.setMedicationNotes(new ArrayList<>());
        }
        if (s.getFollowUp() == null) {
            s.setFollowUp(new ArrayList<>());
        }
        return s;
    }

    /** 人工修正 JSON 解析为通用对象（为空或异常返回 null）。 */
    private Object parseRevised(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            log.warn("revised_structured_json 解析失败，忽略返回 null: {}", e.getMessage());
            return null;
        }
    }

    /** 查询报告下质控问题并按 HIGH → MEDIUM → LOW → 其他 排序。 */
    private List<QcIssue> loadSortedQcIssues(Long reportId) {
        List<QcIssue> issues = qcIssueMapper.selectList(
                new LambdaQueryWrapper<QcIssue>().eq(QcIssue::getReportId, reportId));
        if (issues == null) {
            return new ArrayList<>();
        }
        issues.sort(Comparator.comparingInt((QcIssue q) -> severityOrder(q.getSeverity()))
                .thenComparing(QcIssue::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        return issues;
    }

    private int severityOrder(String severity) {
        if (severity == null) {
            return 3;
        }
        return switch (severity.toUpperCase(java.util.Locale.ROOT)) {
            case "HIGH" -> 0;
            case "MEDIUM" -> 1;
            case "LOW" -> 2;
            default -> 3;
        };
    }

    private AiAnalysisPayload.EvidenceField defaultEvidence(String value) {
        AiAnalysisPayload.EvidenceField f = new AiAnalysisPayload.EvidenceField();
        f.setValue(value);
        f.setEvidenceQuote("");
        return f;
    }

    private void fillDefaultOffsets(AiAnalysisPayload.StructuredInfo info) {
        if (info.getChiefComplaint() != null && info.getChiefComplaint().getMatchStatus() == null) {
            info.getChiefComplaint().setMatchStatus("UNMATCHED");
        }
        if (info.getAllergyHistory() != null && info.getAllergyHistory().getMatchStatus() == null) {
            info.getAllergyHistory().setMatchStatus("UNMATCHED");
        }
    }
}
