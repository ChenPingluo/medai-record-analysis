package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.PageResult;
import com.medai.dto.qc.HandleQcIssueReq;
import com.medai.dto.qc.QcIssueVO;
import com.medai.dto.review.ExportMarkdownVO;
import com.medai.dto.review.ReportListItemVO;
import com.medai.dto.review.ReportListQueryReq;
import com.medai.dto.review.SubmitReviewReq;
import com.medai.dto.review.SubmitReviewVO;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.QcIssue;
import com.medai.entity.SysUser;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.QcIssueMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.ReviewService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 病历质控复核与历史报告业务实现（成员 D）。
 *
 * <p>所有涉及报告/质控/病历的操作均执行归属隔离校验：DOCTOR 仅能操作自己主管（doctor_id=本人）的数据，
 * ADMIN 可操作全系统数据。复核归档严格保留 AI 原始结论不覆盖。</p>
 */
@Service
public class ReviewServiceImpl implements ReviewService {

    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AnalysisReportMapper analysisReportMapper;
    private final QcIssueMapper qcIssueMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final MedicalRecordVersionMapper medicalRecordVersionMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final SysUserMapper sysUserMapper;
    private final ObjectMapper objectMapper;

    /**
     * 构造复核与报告服务实现。
     */
    public ReviewServiceImpl(AnalysisReportMapper analysisReportMapper,
                             QcIssueMapper qcIssueMapper,
                             MedicalRecordMapper medicalRecordMapper,
                             MedicalRecordVersionMapper medicalRecordVersionMapper,
                             PatientInfoMapper patientInfoMapper,
                             SysUserMapper sysUserMapper,
                             ObjectMapper objectMapper) {
        this.analysisReportMapper = analysisReportMapper;
        this.qcIssueMapper = qcIssueMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.medicalRecordVersionMapper = medicalRecordVersionMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.sysUserMapper = sysUserMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<QcIssueVO> listQcIssues(Long reportId) {
        ReportContext ctx = checkReportAccess(reportId);
        List<QcIssue> issues = qcIssueMapper.selectList(Wrappers.lambdaQuery(QcIssue.class)
                .eq(QcIssue::getReportId, ctx.report().getId()));
        issues.sort(Comparator.comparingInt((QcIssue q) -> severityRank(q.getSeverity()))
                .thenComparing(QcIssue::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        return issues.stream().map(QcIssueVO::from).collect(Collectors.toList());
    }

    /**
     * {@inheritDoc}
     *
     * <p>写前加病历行锁并核验报告属于当前版本且处于 PENDING_REVIEW，阻止历史报告与已归档报告被修改。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public QcIssueVO handleQcIssue(Long issueId, HandleQcIssueReq req) {
        QcIssue issue = qcIssueMapper.selectById(issueId);
        if (issue == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "质控问题不存在");
        }
        // 先无锁预读定位病历与患者 ID，再按 sys_user → patient_info → medical_record 顺序加锁复核
        MedicalRecord initialRecord = locateReportRecord(issue.getReportId());
        MedicalRecord lockedRecord = lockAndCheckRecord(initialRecord.getId(), initialRecord.getPatientId());
        AnalysisReport freshReport = reloadAndCheckReport(issue.getReportId(), lockedRecord.getId());
        validateReportWritable(freshReport, lockedRecord, true);

        String handleStatus = req.getHandleStatus().trim().toUpperCase();
        String handleNote = StringUtils.hasText(req.getHandleNote()) ? req.getHandleNote().trim() : null;
        LocalDateTime now = LocalDateTime.now();
        Long userId = UserContext.getUserId();

        LambdaUpdateWrapper<QcIssue> updateWrapper = Wrappers.lambdaUpdate(QcIssue.class)
                .eq(QcIssue::getId, issueId)
                .eq(QcIssue::getReportId, freshReport.getId())
                .set(QcIssue::getHandleStatus, handleStatus)
                .set(QcIssue::getHandleNote, handleNote)
                .set(QcIssue::getHandledBy, userId)
                .set(QcIssue::getHandledAt, now);
        int updated = qcIssueMapper.update(null, updateWrapper);
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "质控问题状态已变更，请刷新后重试");
        }

        issue.setHandleStatus(handleStatus);
        issue.setHandleNote(handleNote);
        issue.setHandledBy(userId);
        issue.setHandledAt(now);
        return QcIssueVO.from(issue);
    }

    /**
     * {@inheritDoc}
     *
     * <p>铁律：
     * 1. 采用归档只读策略：仅允许当前版本最新有效的 PENDING_REVIEW 报告归档，历史/已替代/已归档报告一律返回 409；
     * 2. 未处理的 HIGH 严重质控缺陷（handle_status=OPEN）一律 409 拦截；
     * 3. 人工修正写入 revised_structured_json，绝不覆盖 structured_json 等 AI 原字段；
     * 4. 行级锁 + 双表条件更新防止并发双写或旧报告改写新版本状态。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SubmitReviewVO submitReview(Long reportId, SubmitReviewReq req) {
        // 先无锁预读定位病历与患者 ID，再按 sys_user → patient_info → medical_record 顺序加锁复核
        MedicalRecord initialRecord = locateReportRecord(reportId);
        MedicalRecord record = lockAndCheckRecord(initialRecord.getId(), initialRecord.getPatientId());
        AnalysisReport report = reloadAndCheckReport(reportId, record.getId());
        validateReportWritable(report, record, false);

        Long openHighCount = qcIssueMapper.selectCount(Wrappers.lambdaQuery(QcIssue.class)
                .eq(QcIssue::getReportId, reportId)
                .eq(QcIssue::getSeverity, "HIGH")
                .eq(QcIssue::getHandleStatus, "OPEN"));
        if (openHighCount != null && openHighCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档");
        }

        LocalDateTime now = LocalDateTime.now();
        Long userId = UserContext.getUserId();

        String revisedJson = null;
        if (req.getRevisedStructured() != null) {
            try {
                revisedJson = objectMapper.writeValueAsString(req.getRevisedStructured());
            } catch (JsonProcessingException e) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "人工修正内容格式不正确，无法序列化为 JSON");
            }
        }

        // 1. 条件更新分析报告复核字段（明确不触碰 structured_json / diagnosis_json / suggestions_json / risk_level）
        LambdaUpdateWrapper<AnalysisReport> reportUpdate = Wrappers.lambdaUpdate(AnalysisReport.class)
                .eq(AnalysisReport::getId, reportId)
                .eq(AnalysisReport::getRecordId, record.getId())
                .eq(AnalysisReport::getVersionId, record.getCurrentVersionId())
                .eq(AnalysisReport::getStatus, "PENDING_REVIEW")
                .set(AnalysisReport::getStatus, "REVIEWED")
                .set(AnalysisReport::getReviewedBy, userId)
                .set(AnalysisReport::getReviewedAt, now);
        if (req.getDoctorComment() != null) {
            reportUpdate.set(AnalysisReport::getDoctorComment, req.getDoctorComment());
        }
        if (revisedJson != null) {
            reportUpdate.set(AnalysisReport::getRevisedStructuredJson, revisedJson);
        }
        int reportRows = analysisReportMapper.update(null, reportUpdate);
        if (reportRows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该报告状态或版本已变更，不可重复提交，请刷新后重试");
        }

        // 2. 条件同步更新病历主表归档状态（任一版本/指针/状态不匹配即回滚整次提交）
        LambdaUpdateWrapper<MedicalRecord> recordUpdate = Wrappers.lambdaUpdate(MedicalRecord.class)
                .eq(MedicalRecord::getId, record.getId())
                .eq(MedicalRecord::getCurrentVersionId, report.getVersionId())
                .eq(MedicalRecord::getLatestReportId, reportId)
                .eq(MedicalRecord::getStatus, "PENDING_REVIEW")
                .set(MedicalRecord::getStatus, "REVIEWED")
                .set(MedicalRecord::getLatestReportId, reportId);
        int recordRows = medicalRecordMapper.update(null, recordUpdate);
        if (recordRows == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历版本或状态已变更，本次复核已回滚，请刷新后重试");
        }

        return new SubmitReviewVO(report.getId(), record.getId(), "REVIEWED", now);
    }

    /** 无锁预读定位报告关联病历（仅校验存在性，权限以锁后复核为准）。 */
    private MedicalRecord locateReportRecord(Long reportId) {
        if (reportId == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分析报告不存在");
        }
        AnalysisReport report = analysisReportMapper.selectById(reportId);
        if (report == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分析报告不存在");
        }
        MedicalRecord record = medicalRecordMapper.selectById(report.getRecordId());
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联病历不存在");
        }
        return record;
    }

    /** 按 sys_user → patient_info → medical_record 顺序加行锁并复核账号启用状态、患者存在性、patientId 一致性与数据归属权。 */
    private MedicalRecord lockAndCheckRecord(Long recordId, Long initialPatientId) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "登录已过期或未登录");
        }
        SysUser dbUser = sysUserMapper.selectByIdForUpdate(userId);
        if (dbUser == null || Integer.valueOf(0).equals(dbUser.getStatus())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在，请重新登录");
        }
        if (initialPatientId != null) {
            PatientInfo lockedPatient = patientInfoMapper.selectByIdForUpdate(initialPatientId);
            if (lockedPatient == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "关联患者不存在或已删除");
            }
        }
        MedicalRecord locked = medicalRecordMapper.selectByIdForUpdate(recordId);
        if (locked == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联病历不存在");
        }
        if (!Objects.equals(initialPatientId, locked.getPatientId())) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历关联患者已变更，请刷新后重试");
        }
        if (!"ADMIN".equals(dbUser.getRole()) && !Objects.equals(locked.getDoctorId(), userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
        return locked;
    }

    /** 在持有病历行锁后重新读取报告，确保基于最新已提交快照校验。 */
    private AnalysisReport reloadAndCheckReport(Long reportId, Long recordId) {
        AnalysisReport fresh = analysisReportMapper.selectById(reportId);
        if (fresh == null || !Objects.equals(fresh.getRecordId(), recordId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "分析报告与病历关联已变更，请刷新后重试");
        }
        return fresh;
    }

    /** 统一判定报告当前是否可复核（台账按钮、待复核筛选与复核页共享同一口径）。 */
    private boolean isReportReviewable(AnalysisReport report, MedicalRecord record) {
        return report != null
                && record != null
                && "PENDING_REVIEW".equals(report.getStatus())
                && "PENDING_REVIEW".equals(record.getStatus())
                && record.getCurrentVersionId() != null
                && Objects.equals(report.getVersionId(), record.getCurrentVersionId())
                && record.getLatestReportId() != null
                && Objects.equals(report.getId(), record.getLatestReportId());
    }

    /** 统一校验报告是否允许写操作（归档只读 + 必须对应病历当前版本与最新有效报告指针）。 */
    private void validateReportWritable(AnalysisReport report, MedicalRecord record, boolean qcHandle) {
        if ("SUPERSEDED".equals(report.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    qcHandle ? "该报告已被新版本替代，不可再处置质控项" : "该报告已被新版本替代，请复核最新报告");
        }
        if ("REVIEWED".equals(report.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    qcHandle ? "该报告已完成复核归档（只读），不可再处置质控项" : "该报告已完成复核归档（只读），不可重复提交或修改");
        }
        if (!"PENDING_REVIEW".equals(report.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    qcHandle ? "当前报告状态不允许处置质控项" : "当前报告状态不允许复核归档");
        }
        if (record.getCurrentVersionId() == null || !Objects.equals(report.getVersionId(), record.getCurrentVersionId())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    qcHandle ? "该报告对应历史病历版本（只读），不可再处置质控项" : "该报告对应历史病历版本，不可复核归档，请复核当前最新版本报告");
        }
        if (record.getLatestReportId() == null || !Objects.equals(report.getId(), record.getLatestReportId())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    qcHandle ? "该报告已非当前病历最新有效报告（只读），不可再处置质控项" : "该报告已非当前病历最新有效报告，请复核最新报告");
        }
        if (!"PENDING_REVIEW".equals(record.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    qcHandle ? "当前病历状态已变更，暂不可处置质控项" : "当前病历状态已变更，无法提交复核归档");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PageResult<ReportListItemVO> pageReports(ReportListQueryReq query) {
        ReportListQueryReq q = query == null ? new ReportListQueryReq() : query;
        long pageNum = normalizePageNum(q.getPageNum());
        long pageSize = normalizePageSize(q.getPageSize());

        // 先按数据归属与病历维度条件（recordId / keyword）过滤出可见病历集合，杜绝越权与 in () 空集语法错误
        LambdaQueryWrapper<MedicalRecord> recordQuery = Wrappers.lambdaQuery(MedicalRecord.class);
        if (!UserContext.isAdmin()) {
            recordQuery.eq(MedicalRecord::getDoctorId, UserContext.getUserId());
        }
        if (q.getRecordId() != null) {
            recordQuery.eq(MedicalRecord::getId, q.getRecordId());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            recordQuery.and(w -> w.like(MedicalRecord::getRecordNo, kw)
                    .or().like(MedicalRecord::getTitle, kw));
        }
        List<MedicalRecord> matchedRecords = medicalRecordMapper.selectList(recordQuery);
        if (matchedRecords.isEmpty()) {
            return PageResult.of(Collections.emptyList(), 0L, pageNum, pageSize);
        }

        Map<Long, MedicalRecord> recordMap = matchedRecords.stream()
                .collect(Collectors.toMap(MedicalRecord::getId, Function.identity(), (a, b) -> a));
        List<Long> recordIds = new ArrayList<>(recordMap.keySet());

        LambdaQueryWrapper<AnalysisReport> reportQuery = Wrappers.lambdaQuery(AnalysisReport.class)
                .in(AnalysisReport::getRecordId, recordIds);
        if (StringUtils.hasText(q.getRiskLevel())) {
            reportQuery.eq(AnalysisReport::getRiskLevel, q.getRiskLevel().trim().toUpperCase());
        }
        if (StringUtils.hasText(q.getStatus())) {
            String statusFilter = q.getStatus().trim().toUpperCase();
            reportQuery.eq(AnalysisReport::getStatus, statusFilter);
            // 查询「待复核」时同步校验关联病历当前版本、最新报告指针与病历状态，与工作台 KPI 与复核写校验完全一致（N02）
            if ("PENDING_REVIEW".equals(statusFilter)) {
                reportQuery.apply(
                        "EXISTS (SELECT 1 FROM medical_record mr WHERE mr.id = analysis_report.record_id "
                                + "AND mr.deleted = 0 AND mr.status = 'PENDING_REVIEW' "
                                + "AND mr.current_version_id = analysis_report.version_id "
                                + "AND mr.latest_report_id = analysis_report.id)");
            }
        }
        reportQuery.orderByDesc(AnalysisReport::getCreatedAt).orderByDesc(AnalysisReport::getId);

        Page<AnalysisReport> page = analysisReportMapper.selectPage(new Page<>(pageNum, pageSize), reportQuery);
        List<AnalysisReport> reports = page.getRecords();
        if (reports == null || reports.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), pageNum, pageSize);
        }

        // 批量加载版本号、患者姓名、复核医生姓名映射，避免 N+1 查询
        Set<Long> versionIds = reports.stream().map(AnalysisReport::getVersionId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Integer> versionNoMap = versionIds.isEmpty()
                ? Collections.emptyMap()
                : medicalRecordVersionMapper.selectBatchIds(versionIds).stream()
                .collect(Collectors.toMap(MedicalRecordVersion::getId, MedicalRecordVersion::getVersionNo, (a, b) -> a));

        Set<Long> patientIds = reports.stream()
                .map(r -> recordMap.get(r.getRecordId()))
                .filter(Objects::nonNull)
                .map(MedicalRecord::getPatientId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> patientNameMap = loadPatientNameMap(patientIds);

        Set<Long> reviewerIds = reports.stream().map(AnalysisReport::getReviewedBy)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> reviewerNameMap = reviewerIds.isEmpty()
                ? Collections.emptyMap()
                : sysUserMapper.selectBatchIds(reviewerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getRealName, (a, b) -> a));

        List<ReportListItemVO> voList = new ArrayList<>(reports.size());
        for (AnalysisReport r : reports) {
            MedicalRecord rec = recordMap.get(r.getRecordId());
            ReportListItemVO vo = new ReportListItemVO();
            vo.setReportId(r.getId());
            vo.setRecordId(r.getRecordId());
            vo.setRecordNo(rec != null ? rec.getRecordNo() : null);
            vo.setRecordTitle(rec != null ? rec.getTitle() : null);
            vo.setVersionId(r.getVersionId());
            Integer versionNo = versionNoMap.get(r.getVersionId());
            vo.setVersionNo(versionNo);
            vo.setPatientName(rec != null ? patientNameMap.getOrDefault(rec.getPatientId(), "未知患者") : "未知患者");
            vo.setSource(r.getSource());
            vo.setRiskLevel(r.getRiskLevel());
            vo.setQcSummaryScore(AnalysisReportMetrics.score(r));
            vo.setStatus(r.getStatus());
            vo.setReviewable(isReportReviewable(r, rec));
            vo.setDurationMs(AnalysisReportMetrics.duration(r));
            vo.setReviewedByName(r.getReviewedBy() != null ? reviewerNameMap.get(r.getReviewedBy()) : null);
            vo.setCreatedAt(r.getCreatedAt());
            voList.add(vo);
        }
        return PageResult.of(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ExportMarkdownVO exportMarkdown(Long reportId) {
        ReportContext ctx = checkReportAccess(reportId);
        AnalysisReport report = ctx.report();
        MedicalRecord record = ctx.record();
        MedicalRecordVersion version = ctx.version();

        Integer versionNo = version != null && version.getVersionNo() != null
                ? version.getVersionNo() : (record.getCurrentVersionNo() != null ? record.getCurrentVersionNo() : 1);
        String recordNo = StringUtils.hasText(record.getRecordNo()) ? record.getRecordNo() : "REPORT";
        String fileName = recordNo + "_v" + versionNo + "_分析报告.md";

        PatientInfo patient = record.getPatientId() != null
                ? patientInfoMapper.selectById(record.getPatientId()) : null;
        String reviewerName = report.getReviewedBy() != null ? resolveUserRealName(report.getReviewedBy()) : null;
        List<QcIssue> qcIssues = qcIssueMapper.selectList(Wrappers.lambdaQuery(QcIssue.class)
                .eq(QcIssue::getReportId, reportId));
        qcIssues.sort(Comparator.comparingInt((QcIssue q) -> severityRank(q.getSeverity()))
                .thenComparing(QcIssue::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        String content = buildMarkdownContent(report, record, versionNo, patient, reviewerName, qcIssues);
        return new ExportMarkdownVO(fileName, content);
    }

    // ==================== 私有辅助方法 ====================

    /** 报告上下文三元组（报告 + 病历 + 版本）。 */
    private record ReportContext(AnalysisReport report, MedicalRecord record, MedicalRecordVersion version) {
    }

    /**
     * 校验报告存在性、关联病历存在性及当前登录人归属权限（404/403）。
     */
    private ReportContext checkReportAccess(Long reportId) {
        if (reportId == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分析报告不存在");
        }
        AnalysisReport report = analysisReportMapper.selectById(reportId);
        if (report == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分析报告不存在");
        }
        MedicalRecord record = medicalRecordMapper.selectById(report.getRecordId());
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联病历不存在");
        }
        if (!UserContext.isAdmin() && !Objects.equals(record.getDoctorId(), UserContext.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
        MedicalRecordVersion version = report.getVersionId() != null
                ? medicalRecordVersionMapper.selectById(report.getVersionId()) : null;
        return new ReportContext(report, record, version);
    }

    private Map<Long, String> loadPatientNameMap(Collection<Long> patientIds) {
        if (patientIds == null || patientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<PatientInfo> patients = patientInfoMapper.selectBatchIds(patientIds);
        Map<Long, String> map = new HashMap<>();
        for (PatientInfo p : patients) {
            map.put(p.getId(), p.getName());
        }
        return map;
    }

    private String resolveUserRealName(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        return user != null ? user.getRealName() : null;
    }

    private int severityRank(String severity) {
        if ("HIGH".equals(severity)) {
            return 0;
        }
        if ("MEDIUM".equals(severity)) {
            return 1;
        }
        if ("LOW".equals(severity)) {
            return 2;
        }
        return 3;
    }

    private long normalizePageNum(Long pageNum) {
        return pageNum == null || pageNum < 1 ? 1L : pageNum;
    }

    private long normalizePageSize(Long pageSize) {
        return pageSize == null || pageSize < 1 || pageSize > 100 ? 10L : pageSize;
    }

    // ==================== Markdown 报告构建 ====================

    private String buildMarkdownContent(AnalysisReport report, MedicalRecord record, Integer versionNo,
                                        PatientInfo patient, String reviewerName, List<QcIssue> qcIssues) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("# 智能病历分析与质控报告\n\n");

        sb.append("| 项目 | 内容 |\n| :--- | :--- |\n");
        appendMetaRow(sb, "报告编号", "#" + report.getId());
        appendMetaRow(sb, "病历编号", record.getRecordNo());
        appendMetaRow(sb, "病历标题", record.getTitle());
        appendMetaRow(sb, "病历版本", "v" + versionNo);
        appendMetaRow(sb, "患者姓名", patient != null ? patient.getName() : "未知患者");
        appendMetaRow(sb, "患者性别", genderLabel(patient != null ? patient.getGender() : null));
        appendMetaRow(sb, "患者年龄", patient != null && patient.getAge() != null ? patient.getAge() + " 岁" : "-");
        appendMetaRow(sb, "就诊科室", record.getDepartment());
        appendMetaRow(sb, "档案过敏史", patient != null && StringUtils.hasText(patient.getAllergyHistory())
                ? patient.getAllergyHistory() : "无明确过敏史");
        appendMetaRow(sb, "分析来源", "MOCK".equals(report.getSource()) ? "Mock 演示 (MOCK)" : "DeepSeek 实时 (REAL)");
        appendMetaRow(sb, "分析模型", report.getModelName());
        appendMetaRow(sb, "风险等级", riskLabel(report.getRiskLevel()));
        Integer score = AnalysisReportMetrics.score(report);
        if (score != null) {
            appendMetaRow(sb, "质控评分", score + " / 100 分");
        }
        appendMetaRow(sb, "报告状态", reportStatusLabel(report.getStatus()));
        appendMetaRow(sb, "生成时间", formatTime(report.getCreatedAt()));
        Integer durationMs = AnalysisReportMetrics.duration(report);
        if (durationMs != null) {
            appendMetaRow(sb, "分析耗时", String.format("%.2f 秒（%d ms）", durationMs / 1000.0, durationMs));
        }

        // 一、综合风险与摘要
        sb.append("\n## 一、综合风险判定与病情摘要\n\n");
        sb.append("- **综合风险等级**：").append(riskLabel(report.getRiskLevel())).append('\n');
        sb.append("- **风险判定依据**：").append(textOrDefault(report.getRiskReason(), "未说明")).append("\n\n");
        sb.append("**病情摘要**：\n\n").append(textOrDefault(report.getSummary(), "暂无摘要")).append("\n");

        // 二、结构化信息（JsonNode 容错解析）
        sb.append("\n## 二、病历结构化关键信息\n\n");
        JsonNode structured = readTreeSafely(report.getStructuredJson());
        sb.append("- **主诉**：").append(fieldText(structured != null ? structured.get("chiefComplaint") : null, "未提及")).append("\n");
        appendStringListField(sb, "核心症状", structured != null ? structured.get("symptoms") : null);
        appendStringListField(sb, "既往史", structured != null ? structured.get("pastHistory") : null);
        sb.append("- **过敏史**：").append(fieldText(structured != null ? structured.get("allergyHistory") : null, "未提及")).append("\n\n");

        sb.append("**异常指标与体征**：\n\n");
        sb.append("| 指标名称 | 数值/表现 | 临床意义 |\n| :--- | :--- | :--- |\n");
        JsonNode indicators = structured != null ? structured.get("abnormalIndicators") : null;
        boolean hasIndicator = false;
        if (indicators != null && indicators.isArray()) {
            for (JsonNode node : indicators) {
                if (node == null || node.isNull()) {
                    continue;
                }
                hasIndicator = true;
                sb.append("| ").append(escapeCell(fieldText(node.get("name"), "-")))
                        .append(" | ").append(escapeCell(fieldText(node.get("value"), "-")))
                        .append(" | ").append(escapeCell(fieldText(node.get("interpretation"), "-")))
                        .append(" |\n");
            }
        }
        if (!hasIndicator) {
            sb.append("| 无明确异常指标记录 | - | - |\n");
        }

        // 三、疑似诊断参考
        sb.append("\n## 三、疑似诊断参考\n\n");
        JsonNode diagnoses = readTreeSafely(report.getDiagnosisJson());
        if (diagnoses != null && diagnoses.isArray() && !diagnoses.isEmpty()) {
            int idx = 1;
            for (JsonNode d : diagnoses) {
                if (d == null || d.isNull()) {
                    continue;
                }
                sb.append(idx++).append(". **").append(textOrDefault(d.path("name").asText(null), "未命名诊断"))
                        .append("**（置信度：").append(confidenceLabel(d.path("confidence").asText(""))).append("）\n");
                sb.append("   - 诊断依据：").append(textOrDefault(d.path("basis").asText(null), "未填写")).append('\n');
            }
        } else {
            sb.append("暂无明确疑似诊断参考。\n");
        }

        // 四、临床辅助建议
        sb.append("\n## 四、临床辅助建议\n\n");
        JsonNode suggestions = readTreeSafely(report.getSuggestionsJson());
        appendSuggestionGroup(sb, "进一步检查建议", suggestions != null ? suggestions.get("furtherExams") : null);
        appendSuggestionGroup(sb, "用药注意事项", suggestions != null ? suggestions.get("medicationNotes") : null);
        appendSuggestionGroup(sb, "随访与处置建议", suggestions != null ? suggestions.get("followUp") : null);

        // 五、病历质控问题与处置情况
        sb.append("\n## 五、病历质控问题与处置情况\n\n");
        if (qcIssues.isEmpty()) {
            sb.append("本次分析未检出需整改的病历质控缺陷。\n");
        } else {
            sb.append("| 序号 | 严重度 | 来源 | 问题标题 | 问题描述 | 处置状态 | 处置备注 |\n");
            sb.append("| :--- | :--- | :--- | :--- | :--- | :--- | :--- |\n");
            int idx = 1;
            for (QcIssue q : qcIssues) {
                sb.append("| ").append(idx++)
                        .append(" | ").append(severityLabel(q.getSeverity()))
                        .append(" | ").append("AI".equals(q.getIssueSource()) ? "AI 语义" : "规则引擎")
                        .append(" | ").append(escapeCell(q.getTitle()))
                        .append(" | ").append(escapeCell(q.getDescription()))
                        .append(" | ").append(handleStatusLabel(q.getHandleStatus()))
                        .append(" | ").append(escapeCell(q.getHandleNote()))
                        .append(" |\n");
            }
        }

        // 六、医生人工复核意见（存在复核意见或人工修正时输出）
        if (StringUtils.hasText(report.getDoctorComment()) || StringUtils.hasText(report.getRevisedStructuredJson())) {
            sb.append("\n## 六、医生人工复核意见\n\n");
            sb.append("- **复核医生**：").append(textOrDefault(reviewerName, "未记录")).append('\n');
            sb.append("- **复核时间**：").append(formatTime(report.getReviewedAt())).append('\n');
            sb.append("- **复核意见**：").append(textOrDefault(report.getDoctorComment(), "无")).append("\n\n");
            if (StringUtils.hasText(report.getRevisedStructuredJson())) {
                sb.append("**医生人工修正内容**：\n\n```json\n");
                sb.append(prettyJsonSafely(report.getRevisedStructuredJson()));
                sb.append("\n```\n\n");
            }
            sb.append("> 注：医生人工修正内容独立保存于 `revised_structured_json`，AI 原始结论（`structured_json`、`risk_level` 等）完整保留未覆盖。\n");
        }

        sb.append("\n---\n\n");
        sb.append("> **免责声明**：本报告由 AI 辅助生成，仅供临床参考，不能替代执业医师的最终诊断与处方决策。\n");
        return sb.toString();
    }

    private JsonNode readTreeSafely(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    private String prettyJsonSafely(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(node);
        } catch (Exception e) {
            return json;
        }
    }

    /** 从 JsonNode 中读取字段文本：兼容 {value:"..."} 对象结构与纯字符串结构。 */
    private String fieldText(JsonNode node, String defaultValue) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return defaultValue;
        }
        if (node.isTextual()) {
            return StringUtils.hasText(node.asText()) ? node.asText() : defaultValue;
        }
        if (node.isObject()) {
            JsonNode value = node.get("value");
            if (value != null && value.isTextual() && StringUtils.hasText(value.asText())) {
                return value.asText();
            }
        }
        return defaultValue;
    }

    private void appendStringListField(StringBuilder sb, String label, JsonNode arrayNode) {
        List<String> values = extractStringList(arrayNode);
        sb.append("- **").append(label).append("**：");
        if (values.isEmpty()) {
            sb.append("未提及\n");
        } else {
            sb.append(values.stream().map(v -> "「" + v + "」").collect(Collectors.joining("、"))).append('\n');
        }
    }

    private void appendSuggestionGroup(StringBuilder sb, String title, JsonNode arrayNode) {
        sb.append("### ").append(title).append("\n\n");
        List<String> values = extractStringList(arrayNode);
        if (values.isEmpty()) {
            sb.append("- 暂无\n\n");
            return;
        }
        for (String v : values) {
            sb.append("- ").append(v.replace('\n', ' ')).append('\n');
        }
        sb.append('\n');
    }

    private List<String> extractStringList(JsonNode arrayNode) {
        List<String> result = new ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            for (JsonNode n : arrayNode) {
                String text = fieldText(n, "");
                if (StringUtils.hasText(text)) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    private void appendMetaRow(StringBuilder sb, String key, Object value) {
        sb.append("| ").append(key).append(" | ").append(escapeCell(value == null ? "-" : String.valueOf(value))).append(" |\n");
    }

    private String escapeCell(String text) {
        if (text == null) {
            return "-";
        }
        return text.replace("|", "\\|").replace("\r", " ").replace("\n", " ").trim();
    }

    private String textOrDefault(String text, String defaultValue) {
        return StringUtils.hasText(text) ? text : defaultValue;
    }

    private String formatTime(LocalDateTime time) {
        return time != null ? time.format(DATE_TIME_FORMAT) : "-";
    }

    private String genderLabel(String gender) {
        if ("MALE".equals(gender)) {
            return "男";
        }
        if ("FEMALE".equals(gender)) {
            return "女";
        }
        return "未知";
    }

    private String riskLabel(String riskLevel) {
        if ("HIGH".equals(riskLevel)) {
            return "高风险 (HIGH)";
        }
        if ("MEDIUM".equals(riskLevel)) {
            return "中风险 (MEDIUM)";
        }
        if ("LOW".equals(riskLevel)) {
            return "低风险 (LOW)";
        }
        return "未评估";
    }

    private String confidenceLabel(String confidence) {
        if ("HIGH".equalsIgnoreCase(confidence)) {
            return "高";
        }
        if ("MEDIUM".equalsIgnoreCase(confidence)) {
            return "中";
        }
        if ("LOW".equalsIgnoreCase(confidence)) {
            return "低";
        }
        return "未标注";
    }

    private String reportStatusLabel(String status) {
        if ("REVIEWED".equals(status)) {
            return "已复核归档 (REVIEWED)";
        }
        if ("SUPERSEDED".equals(status)) {
            return "已被新版本替代 (SUPERSEDED)";
        }
        return "待复核 (PENDING_REVIEW)";
    }

    private String severityLabel(String severity) {
        if ("HIGH".equals(severity)) {
            return "严重 (HIGH)";
        }
        if ("MEDIUM".equals(severity)) {
            return "中度 (MEDIUM)";
        }
        return "提醒 (LOW)";
    }

    private String handleStatusLabel(String handleStatus) {
        if ("CONFIRMED".equals(handleStatus)) {
            return "已确认";
        }
        if ("IGNORED".equals(handleStatus)) {
            return "已忽略";
        }
        if ("FIXED".equals(handleStatus)) {
            return "已修订";
        }
        return "待处理";
    }
}
