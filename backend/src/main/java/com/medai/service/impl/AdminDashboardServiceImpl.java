package com.medai.service.impl;

import com.medai.common.util.LogErrorSanitizer;
import com.medai.config.DeepSeekProperties;
import com.medai.dto.admin.vo.AdminDashboardVO;
import com.medai.mapper.AdminDashboardMapper;
import com.medai.service.AdminDashboardService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 后台管理总控台聚合统计服务实现（严格遵循 docs/16 §3.1.2 统计口径）。
 */
@Service
public class AdminDashboardServiceImpl implements AdminDashboardService {

    private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final AdminDashboardMapper adminDashboardMapper;
    private final DeepSeekProperties deepSeekProperties;
    private final AiModelConfigResolver aiModelConfigResolver;

    /**
     * 构造管理总控台统计服务。
     *
     * @param adminDashboardMapper  总控台聚合查询 Mapper
     * @param deepSeekProperties    DeepSeek 运行配置
     * @param aiModelConfigResolver 统一生效模型配置解析器
     */
    public AdminDashboardServiceImpl(AdminDashboardMapper adminDashboardMapper,
                                     DeepSeekProperties deepSeekProperties,
                                     AiModelConfigResolver aiModelConfigResolver) {
        this.adminDashboardMapper = adminDashboardMapper;
        this.deepSeekProperties = deepSeekProperties;
        this.aiModelConfigResolver = aiModelConfigResolver;
    }

    /**
     * {@inheritDoc}
     *
     * <p>使用只读可重复读事务保证 7 大区块与质控报表导出读取同一 MVCC 一致性快照（F06），
     * 聚合返回后立即释放连接，工作簿生成在事务外完成。</p>
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminDashboardVO getDashboard() {
        return buildDashboard(LocalDate.now(BEIJING_ZONE));
    }

    /**
     * 按指定北京日期构建总控台 7 大区块（便于单元测试固定时间窗口）。
     *
     * @param today 北京时间当日日期
     * @return 总控台聚合 VO
     */
    AdminDashboardVO buildDashboard(LocalDate today) {
        LocalDate startDate = today.minusDays(6);
        LocalDateTime startTime = startDate.atStartOfDay();
        LocalDateTime endTime = today.plusDays(1).atStartOfDay();

        AdminDashboardVO vo = new AdminDashboardVO();
        vo.setSystemOverview(buildSystemOverview());
        vo.setAiOverview(buildAiOverview(startTime, endTime));
        vo.setDepartmentQcStats(buildDepartmentQcStats());
        vo.setTopQcIssues(buildTopQcIssues());
        vo.setDailySystemTrend(buildDailySystemTrend(startDate, startTime, endTime));
        vo.setDoctorWorkload(buildDoctorWorkload());
        vo.setRecentFailLogs(buildRecentFailLogs());
        return vo;
    }

    /** 构建区块 1：系统用户、病历归档、平均质控分与回收站数量概览。 */
    private AdminDashboardVO.SystemOverview buildSystemOverview() {
        AdminDashboardVO.SystemOverview overview = new AdminDashboardVO.SystemOverview();
        AdminDashboardMapper.UserCountRow userCounts = adminDashboardMapper.selectUserCounts();
        if (userCounts != null) {
            overview.setTotalUsers(userCounts.getTotalUsers());
            overview.setTotalDoctors(userCounts.getTotalDoctors());
            overview.setActiveDoctors(userCounts.getActiveDoctors());
            overview.setDisabledUsers(userCounts.getDisabledUsers());
            overview.setAdminCount(userCounts.getAdminCount());
        }

        AdminDashboardMapper.PatientCountRow patientCounts = adminDashboardMapper.selectPatientCounts();
        if (patientCounts != null) {
            overview.setTotalPatients(patientCounts.getTotalPatients());
            overview.setDeletedPatients(patientCounts.getDeletedPatients());
        }

        AdminDashboardMapper.RecordCountRow recordCounts = adminDashboardMapper.selectRecordCounts();
        if (recordCounts != null) {
            overview.setTotalRecords(recordCounts.getTotalRecords());
            overview.setReviewedRecords(recordCounts.getReviewedRecords());
            overview.setPendingReviewRecords(recordCounts.getPendingReviewRecords());
            overview.setDeletedRecords(recordCounts.getDeletedRecords());
        }

        overview.setArchiveRate(calcPercent(overview.getReviewedRecords(), overview.getTotalRecords()));
        Double globalAvgScore = adminDashboardMapper.selectGlobalAvgQcScore();
        // 全院无有效质控报告时与 StatsServiceImpl 保持一致默认 100.0
        overview.setAvgQcScore(globalAvgScore != null ? roundOneDecimal(globalAvgScore) : 100.0);
        return overview;
    }

    /** 构建区块 2：AI 运行模式、生效模型、近 7 日报告产量及操作日志失败占比。 */
    private AdminDashboardVO.AiOverview buildAiOverview(LocalDateTime startTime, LocalDateTime endTime) {
        AdminDashboardVO.AiOverview ai = new AdminDashboardVO.AiOverview();
        ai.setMockEnabled(deepSeekProperties.isMockEnabled());
        AiModelConfigResolver.EffectiveModel effective = aiModelConfigResolver.resolveDefaultEffectiveModel();
        if (effective != null) {
            ai.setEffectiveModelName(effective.modelName());
            ai.setModelSourceLabel(effective.sourceLabel());
        } else {
            ai.setEffectiveModelName(deepSeekProperties.getModel());
        }

        ai.setTotalAnalyses(adminDashboardMapper.countTotalAnalyses());

        AdminDashboardMapper.RecentAnalysisStatsRow analysisStats =
                adminDashboardMapper.selectRecentAnalysisStats(startTime, endTime);
        if (analysisStats != null) {
            ai.setRecent7dAnalyses(analysisStats.getRecent7dAnalyses());
            ai.setRealAnalysisCount(analysisStats.getRealAnalysisCount());
            ai.setMockAnalysisCount(analysisStats.getMockAnalysisCount());
            ai.setAvgDurationMs(analysisStats.getAvgDurationMs());
        }

        AdminDashboardMapper.ChatStatsRow chatStats = adminDashboardMapper.selectChatStats(startTime, endTime);
        if (chatStats != null) {
            ai.setTotalChatMessages(chatStats.getTotalChatMessages());
            ai.setRecent7dChatMessages(chatStats.getRecent7dChatMessages());
        }

        AdminDashboardMapper.LogStatsRow logStats = adminDashboardMapper.selectRecentLogStats(startTime, endTime);
        if (logStats != null) {
            ai.setRecent7dLogCount(logStats.getRecent7dLogCount());
            ai.setRecent7dFailCount(logStats.getRecent7dFailCount());
        }
        ai.setRecent7dFailRate(calcPercent(ai.getRecent7dFailCount(), ai.getRecent7dLogCount()));
        return ai;
    }

    /** 构建区块 3：各科室病历量、归档率、高风险数与平均质控分。 */
    private List<AdminDashboardVO.DepartmentQcStatItem> buildDepartmentQcStats() {
        List<AdminDashboardMapper.DeptQcRawRow> rows = adminDashboardMapper.selectDepartmentQcStats();
        if (rows == null || rows.isEmpty()) {
            return new ArrayList<>();
        }
        List<AdminDashboardVO.DepartmentQcStatItem> items = new ArrayList<>(rows.size());
        for (AdminDashboardMapper.DeptQcRawRow row : rows) {
            double archiveRate = calcPercent(row.getReviewedCount(), row.getRecordCount());
            Double avgScore = row.getAvgQcScore() != null ? roundOneDecimal(row.getAvgQcScore()) : null;
            items.add(new AdminDashboardVO.DepartmentQcStatItem(
                    row.getDepartment(),
                    row.getRecordCount(),
                    row.getPendingReviewCount(),
                    row.getReviewedCount(),
                    archiveRate,
                    row.getHighRiskCount(),
                    avgScore
            ));
        }
        items.sort(Comparator.comparingLong(AdminDashboardVO.DepartmentQcStatItem::getRecordCount).reversed()
                .thenComparing(item -> item.getDepartment() == null ? "" : item.getDepartment()));
        return items;
    }

    /** 构建区块 4：高频质控缺陷 TOP 6（保持 SQL 按四列联合分组结果，禁止按 ruleCode 二次合并）。 */
    private List<AdminDashboardVO.TopQcIssueItem> buildTopQcIssues() {
        List<AdminDashboardVO.TopQcIssueItem> items = adminDashboardMapper.selectTopQcIssues();
        return items != null ? items : new ArrayList<>();
    }

    /** 构建区块 5：北京时间近 7 日运行趋势，按日期升序排列，缺失日补零。 */
    private List<AdminDashboardVO.DailySystemTrendItem> buildDailySystemTrend(LocalDate startDate,
                                                                              LocalDateTime startTime,
                                                                              LocalDateTime endTime) {
        Map<String, Long> analysisMap = toDateCountMap(
                adminDashboardMapper.selectDailyAnalysisTrend(startTime, endTime));
        Map<String, Long> chatMap = toDateCountMap(
                adminDashboardMapper.selectDailyChatTrend(startTime, endTime));
        Map<String, Long> failLogMap = toDateCountMap(
                adminDashboardMapper.selectDailyFailLogTrend(startTime, endTime));

        List<AdminDashboardVO.DailySystemTrendItem> trend = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            String dateKey = startDate.plusDays(i).format(DATE_FORMAT);
            trend.add(new AdminDashboardVO.DailySystemTrendItem(
                    dateKey,
                    analysisMap.getOrDefault(dateKey, 0L),
                    chatMap.getOrDefault(dateKey, 0L),
                    failLogMap.getOrDefault(dateKey, 0L)
            ));
        }
        return trend;
    }

    /** 构建区块 6：医生在管工作量（分别聚合患者与病历后按 userId 合并）。 */
    private List<AdminDashboardVO.DoctorWorkloadItem> buildDoctorWorkload() {
        List<AdminDashboardMapper.DoctorBaseRow> doctors = adminDashboardMapper.selectAllDoctors();
        if (doctors == null || doctors.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, Long> patientCountMap = new HashMap<>();
        List<AdminDashboardMapper.DoctorPatientCountRow> patientRows =
                adminDashboardMapper.selectActivePatientCountsByDoctor();
        if (patientRows != null) {
            for (AdminDashboardMapper.DoctorPatientCountRow row : patientRows) {
                if (row.getDoctorId() != null) {
                    patientCountMap.put(row.getDoctorId(), row.getPatientCount());
                }
            }
        }

        Map<Long, AdminDashboardMapper.DoctorRecordStatsRow> recordStatsMap = new HashMap<>();
        List<AdminDashboardMapper.DoctorRecordStatsRow> recordRows =
                adminDashboardMapper.selectActiveRecordStatsByDoctor();
        if (recordRows != null) {
            for (AdminDashboardMapper.DoctorRecordStatsRow row : recordRows) {
                if (row.getDoctorId() != null) {
                    recordStatsMap.put(row.getDoctorId(), row);
                }
            }
        }

        List<AdminDashboardVO.DoctorWorkloadItem> result = new ArrayList<>(doctors.size());
        for (AdminDashboardMapper.DoctorBaseRow doctor : doctors) {
            AdminDashboardVO.DoctorWorkloadItem item = new AdminDashboardVO.DoctorWorkloadItem();
            item.setUserId(doctor.getUserId());
            item.setUsername(doctor.getUsername());
            item.setRealName(doctor.getRealName());
            item.setDepartment(doctor.getDepartment());
            item.setStatus(doctor.getStatus());
            item.setPatientCount(patientCountMap.getOrDefault(doctor.getUserId(), 0L));

            AdminDashboardMapper.DoctorRecordStatsRow rStats = recordStatsMap.get(doctor.getUserId());
            long recordCount = rStats != null ? rStats.getRecordCount() : 0L;
            long reviewedCount = rStats != null ? rStats.getReviewedCount() : 0L;
            Double avgScore = (rStats != null && rStats.getAvgQcScore() != null)
                    ? roundOneDecimal(rStats.getAvgQcScore()) : null;

            item.setRecordCount(recordCount);
            item.setReviewedCount(reviewedCount);
            item.setArchiveRate(calcPercent(reviewedCount, recordCount));
            item.setAvgQcScore(avgScore);
            result.add(item);
        }
        result.sort(Comparator.comparingLong(AdminDashboardVO.DoctorWorkloadItem::getRecordCount).reversed()
                .thenComparing(AdminDashboardVO.DoctorWorkloadItem::getUserId, Comparator.nullsLast(Long::compareTo)));
        return result;
    }

    /** 构建区块 7：最新 8 条失败操作日志速览（对异常摘要执行统一输出脱敏，保护历史存量行）。 */
    private List<AdminDashboardVO.RecentFailLogItem> buildRecentFailLogs() {
        List<AdminDashboardVO.RecentFailLogItem> logs = adminDashboardMapper.selectRecentFailLogs();
        if (logs == null || logs.isEmpty()) {
            return new ArrayList<>();
        }
        for (AdminDashboardVO.RecentFailLogItem item : logs) {
            if (item != null) {
                item.setErrorMsg(LogErrorSanitizer.sanitizeForOutput(item.getErrorMsg(), item.getRequestId()));
            }
        }
        return logs;
    }

    private Map<String, Long> toDateCountMap(List<AdminDashboardMapper.DailyCountRow> rows) {
        Map<String, Long> map = new HashMap<>();
        if (rows != null) {
            for (AdminDashboardMapper.DailyCountRow row : rows) {
                if (row.getStatDate() != null) {
                    map.put(row.getStatDate(), row.getCnt());
                }
            }
        }
        return map;
    }

    /** 计算百分数并按四舍五入保留 1 位小数，分母非正时返回 0.0。 */
    static double calcPercent(long numerator, long denominator) {
        if (denominator <= 0) {
            return 0.0;
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    /** 对均分按四舍五入保留 1 位小数。 */
    private static double roundOneDecimal(double value) {
        return BigDecimal.valueOf(value)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
