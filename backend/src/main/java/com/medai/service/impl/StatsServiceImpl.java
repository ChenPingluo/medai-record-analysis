package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.medai.common.context.UserContext;
import com.medai.dto.stats.WorkbenchStatsVO;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.service.StatsService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 工作台统计看板业务实现（成员 D）。
 *
 * <p>严格按角色隔离：非管理员仅统计 doctor_id = 当前用户 的病历及其关联报告与名下患者；
 * 管理员统计全系统未删除病历。风险分布、高危数、质控均分与待办指针均只认当前版本的有效报告，避免历史脏指针污染统计。</p>
 */
@Service
public class StatsServiceImpl implements StatsService {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final MedicalRecordMapper medicalRecordMapper;
    private final AnalysisReportMapper analysisReportMapper;
    private final PatientInfoMapper patientInfoMapper;

    /**
     * 构造工作台统计服务。
     */
    public StatsServiceImpl(MedicalRecordMapper medicalRecordMapper,
                            AnalysisReportMapper analysisReportMapper,
                            PatientInfoMapper patientInfoMapper) {
        this.medicalRecordMapper = medicalRecordMapper;
        this.analysisReportMapper = analysisReportMapper;
        this.patientInfoMapper = patientInfoMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public WorkbenchStatsVO getWorkbenchStats() {
        boolean admin = UserContext.isAdmin();
        Long currentUserId = UserContext.getUserId();

        // 1. 可见病历集合（MyBatis-Plus 自动过滤逻辑删除 deleted = 0）
        LambdaQueryWrapper<MedicalRecord> recordWrapper = Wrappers.lambdaQuery(MedicalRecord.class);
        if (!admin) {
            recordWrapper.eq(MedicalRecord::getDoctorId, currentUserId);
        }
        List<MedicalRecord> visibleRecords = medicalRecordMapper.selectList(recordWrapper);
        if (visibleRecords == null) {
            visibleRecords = new ArrayList<>();
        }

        // 2. 可见病历关联的全部分析报告（allReports 用于趋势，effectiveReports 仅保留匹配当前版本的有效报告）
        List<Long> recordIds = visibleRecords.stream().map(MedicalRecord::getId)
                .filter(Objects::nonNull).collect(Collectors.toList());
        List<AnalysisReport> allReports = new ArrayList<>();
        if (!recordIds.isEmpty()) {
            List<AnalysisReport> queried = analysisReportMapper.selectList(Wrappers.lambdaQuery(AnalysisReport.class)
                    .in(AnalysisReport::getRecordId, recordIds));
            if (queried != null) {
                allReports = queried;
            }
        }
        Map<Long, AnalysisReport> reportById = allReports.stream()
                .filter(r -> r.getId() != null)
                .collect(Collectors.toMap(AnalysisReport::getId, Function.identity(), (a, b) -> a));
        Map<Long, AnalysisReport> effectiveReportByRecord = buildEffectiveReportMap(visibleRecords, reportById);

        WorkbenchStatsVO vo = new WorkbenchStatsVO();
        vo.setOverview(buildOverview(visibleRecords, effectiveReportByRecord, admin, currentUserId));
        vo.setRiskDistribution(buildRiskDistribution(visibleRecords, effectiveReportByRecord));
        vo.setDepartmentStats(buildDepartmentStats(visibleRecords, effectiveReportByRecord));
        vo.setDailyTrend(buildDailyTrend(visibleRecords, allReports));
        vo.setTodoRecords(buildTodoRecords(visibleRecords, effectiveReportByRecord));
        return vo;
    }

    /**
     * 筛选每份病历对应的「当前版本有效报告」：
     * 仅当病历非草稿、latestReportId 与 currentVersionId 均非空且报告归属该病历当前版本、状态非 SUPERSEDED 时计入统计。
     */
    private Map<Long, AnalysisReport> buildEffectiveReportMap(List<MedicalRecord> records,
                                                              Map<Long, AnalysisReport> reportById) {
        Map<Long, AnalysisReport> map = new HashMap<>();
        for (MedicalRecord r : records) {
            if (r == null || r.getId() == null || "DRAFT".equals(r.getStatus())) {
                continue;
            }
            if (r.getLatestReportId() == null || r.getCurrentVersionId() == null) {
                continue;
            }
            AnalysisReport report = reportById.get(r.getLatestReportId());
            if (report == null) {
                continue;
            }
            if (!Objects.equals(report.getRecordId(), r.getId())
                    || !Objects.equals(report.getVersionId(), r.getCurrentVersionId())
                    || "SUPERSEDED".equals(report.getStatus())) {
                continue;
            }
            map.put(r.getId(), report);
        }
        return map;
    }

    /** 读取病历的有效风险等级（无当前版本有效报告时返回 null）。 */
    private String effectiveRiskLevel(MedicalRecord record, Map<Long, AnalysisReport> effectiveReportByRecord) {
        AnalysisReport report = record == null ? null : effectiveReportByRecord.get(record.getId());
        return report != null ? report.getRiskLevel() : null;
    }

    /** 构建 overview 核心 KPI 指标（全部基于当前状态与当前版本有效报告实时统计）。 */
    private WorkbenchStatsVO.Overview buildOverview(List<MedicalRecord> records,
                                                    Map<Long, AnalysisReport> effectiveReportByRecord,
                                                    boolean admin, Long currentUserId) {
        WorkbenchStatsVO.Overview overview = new WorkbenchStatsVO.Overview();
        overview.setTotalRecords((long) records.size());
        overview.setDraftCount(records.stream().filter(r -> "DRAFT".equals(r.getStatus())).count());
        overview.setPendingReviewCount(records.stream().filter(r -> "PENDING_REVIEW".equals(r.getStatus())).count());
        overview.setReviewedCount(records.stream().filter(r -> "REVIEWED".equals(r.getStatus())).count());
        overview.setHighRiskCount(records.stream()
                .filter(r -> "HIGH".equals(effectiveRiskLevel(r, effectiveReportByRecord))).count());

        Long patientCount;
        if (admin) {
            patientCount = patientInfoMapper.selectCount(null);
        } else {
            patientCount = patientInfoMapper.selectCount(Wrappers.lambdaQuery(PatientInfo.class)
                    .eq(PatientInfo::getCreatorId, currentUserId));
        }
        overview.setTotalPatients(patientCount != null ? patientCount : 0L);

        List<Integer> scores = effectiveReportByRecord.values().stream()
                .map(AnalysisReport::getQcSummaryScore)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        if (scores.isEmpty()) {
            // 无有效质控报告时默认满分，表示当前无扣分缺陷
            overview.setAvgQcScore(100.0);
        } else {
            double avg = scores.stream().mapToInt(Integer::intValue).average().orElse(100.0);
            overview.setAvgQcScore(Math.round(avg * 10.0) / 10.0);
        }
        return overview;
    }

    /** 构建固定三条的风险等级分布（仅统计当前版本有效报告）。 */
    private List<WorkbenchStatsVO.RiskDistItem> buildRiskDistribution(List<MedicalRecord> records,
                                                                      Map<Long, AnalysisReport> effectiveReportByRecord) {
        List<WorkbenchStatsVO.RiskDistItem> list = new ArrayList<>(3);
        list.add(new WorkbenchStatsVO.RiskDistItem("HIGH", "高风险",
                records.stream().filter(r -> "HIGH".equals(effectiveRiskLevel(r, effectiveReportByRecord))).count()));
        list.add(new WorkbenchStatsVO.RiskDistItem("MEDIUM", "中风险",
                records.stream().filter(r -> "MEDIUM".equals(effectiveRiskLevel(r, effectiveReportByRecord))).count()));
        list.add(new WorkbenchStatsVO.RiskDistItem("LOW", "低风险",
                records.stream().filter(r -> "LOW".equals(effectiveRiskLevel(r, effectiveReportByRecord))).count()));
        return list;
    }

    /** 构建科室统计（按病历数降序，最多前 8 个科室）。 */
    private List<WorkbenchStatsVO.DeptStatItem> buildDepartmentStats(List<MedicalRecord> records,
                                                                     Map<Long, AnalysisReport> effectiveReportByRecord) {
        Map<String, List<MedicalRecord>> grouped = records.stream()
                .filter(r -> StringUtils.hasText(r.getDepartment()))
                .collect(Collectors.groupingBy(MedicalRecord::getDepartment));
        List<WorkbenchStatsVO.DeptStatItem> list = new ArrayList<>();
        for (Map.Entry<String, List<MedicalRecord>> entry : grouped.entrySet()) {
            List<MedicalRecord> deptRecords = entry.getValue();
            long highCount = deptRecords.stream()
                    .filter(r -> "HIGH".equals(effectiveRiskLevel(r, effectiveReportByRecord))).count();
            list.add(new WorkbenchStatsVO.DeptStatItem(entry.getKey(), (long) deptRecords.size(), highCount));
        }
        list.sort(Comparator.comparing(WorkbenchStatsVO.DeptStatItem::getRecordCount).reversed()
                .thenComparing(WorkbenchStatsVO.DeptStatItem::getDepartment));
        return list.stream().limit(8).collect(Collectors.toList());
    }

    /** 构建最近 7 个自然日连续趋势（无数据日期补 0）。 */
    private List<WorkbenchStatsVO.DailyTrendItem> buildDailyTrend(List<MedicalRecord> records, List<AnalysisReport> allReports) {
        LocalDate today = LocalDate.now();
        List<WorkbenchStatsVO.DailyTrendItem> list = new ArrayList<>(7);
        for (int offset = 6; offset >= 0; offset--) {
            LocalDate day = today.minusDays(offset);
            long recordCount = records.stream()
                    .filter(r -> r.getCreatedAt() != null && r.getCreatedAt().toLocalDate().equals(day))
                    .count();
            long analysisCount = allReports.stream()
                    .filter(r -> r.getCreatedAt() != null && r.getCreatedAt().toLocalDate().equals(day))
                    .count();
            list.add(new WorkbenchStatsVO.DailyTrendItem(day.format(DATE_FORMAT), recordCount, analysisCount));
        }
        return list;
    }

    /** 构建待处理与高风险病历快捷列表（HIGH 优先、待复核优先，再按更新时间倒序，取前 8 条）。 */
    private List<WorkbenchStatsVO.TodoRecordItem> buildTodoRecords(List<MedicalRecord> records,
                                                                   Map<Long, AnalysisReport> effectiveReportByRecord) {
        Set<String> todoStatuses = Set.of("DRAFT", "FAILED", "PENDING_REVIEW", "ANALYZING");
        List<MedicalRecord> todoRecords = records.stream()
                .filter(r -> todoStatuses.contains(r.getStatus())
                        || "HIGH".equals(effectiveRiskLevel(r, effectiveReportByRecord)))
                .sorted(Comparator
                        .comparingInt((MedicalRecord r) -> "HIGH".equals(effectiveRiskLevel(r, effectiveReportByRecord)) ? 0 : 1)
                        .thenComparingInt(r -> todoStatusRank(r.getStatus()))
                        .thenComparing(MedicalRecord::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(8)
                .collect(Collectors.toList());

        Set<Long> patientIds = todoRecords.stream().map(MedicalRecord::getPatientId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> patientNameMap = new HashMap<>();
        if (!patientIds.isEmpty()) {
            for (PatientInfo p : patientInfoMapper.selectBatchIds(patientIds)) {
                patientNameMap.put(p.getId(), p.getName());
            }
        }

        List<WorkbenchStatsVO.TodoRecordItem> result = new ArrayList<>(todoRecords.size());
        for (MedicalRecord r : todoRecords) {
            AnalysisReport effective = effectiveReportByRecord.get(r.getId());
            WorkbenchStatsVO.TodoRecordItem item = new WorkbenchStatsVO.TodoRecordItem();
            item.setRecordId(r.getId());
            item.setRecordNo(r.getRecordNo());
            item.setTitle(r.getTitle());
            item.setPatientName(patientNameMap.getOrDefault(r.getPatientId(), "未知患者"));
            item.setDepartment(r.getDepartment());
            item.setStatus(r.getStatus());
            item.setLatestRiskLevel(effective != null ? effective.getRiskLevel() : null);
            item.setLatestReportId(effective != null ? effective.getId() : null);
            item.setUpdatedAt(r.getUpdatedAt());
            result.add(item);
        }
        return result;
    }

    private int todoStatusRank(String status) {
        if ("PENDING_REVIEW".equals(status)) {
            return 0;
        }
        if ("FAILED".equals(status)) {
            return 1;
        }
        if ("DRAFT".equals(status)) {
            return 2;
        }
        return 3;
    }
}
