package com.medai.dto.admin.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 后台管理端总控台聚合响应 VO（7 大区块，严格对齐 docs/16 §3.1.2 与 §4.1）。
 */
@Data
public class AdminDashboardVO {

    /** 系统用户、病历归档与回收站概览 */
    private SystemOverview systemOverview = new SystemOverview();
    /** AI 运行状态、近 7 日产量与操作日志失败占比 */
    private AiOverview aiOverview = new AiOverview();
    /** 各科室病历量、归档率、高风险数与平均质控分 */
    private List<DepartmentQcStatItem> departmentQcStats = new ArrayList<>();
    /** 高频质控缺陷 TOP 6（按来源+规则编码+标题+严重度分组） */
    private List<TopQcIssueItem> topQcIssues = new ArrayList<>();
    /** 近 7 日系统运行趋势（北京时间，缺失日补零，固定 7 天） */
    private List<DailySystemTrendItem> dailySystemTrend = new ArrayList<>();
    /** 医生在管工作量明细 */
    private List<DoctorWorkloadItem> doctorWorkload = new ArrayList<>();
    /** 最新 8 条系统异常操作日志 */
    private List<RecentFailLogItem> recentFailLogs = new ArrayList<>();

    /** 系统全局与归档概览。 */
    @Data
    public static class SystemOverview {
        private long totalUsers;
        private long totalDoctors;
        private long activeDoctors;
        private long disabledUsers;
        private long adminCount;
        private long totalPatients;
        private long totalRecords;
        private long reviewedRecords;
        private long pendingReviewRecords;
        private double archiveRate;
        private Double avgQcScore;
        private long deletedPatients;
        private long deletedRecords;
    }

    /** AI 引擎配置、分析报告产量与异常日志占比。 */
    @Data
    public static class AiOverview {
        private boolean mockEnabled;
        private String effectiveModelName;
        private String modelSourceLabel;
        private long totalAnalyses;
        private long recent7dAnalyses;
        private long realAnalysisCount;
        private long mockAnalysisCount;
        /** 近 7 日报告平均耗时（毫秒）；无样本时为 null */
        private Integer avgDurationMs;
        private long totalChatMessages;
        private long recent7dChatMessages;
        private long recent7dLogCount;
        private long recent7dFailCount;
        private double recent7dFailRate;
    }

    /** 科室质控统计项。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentQcStatItem {
        private String department;
        private long recordCount;
        private long pendingReviewCount;
        private long reviewedCount;
        private double archiveRate;
        private long highRiskCount;
        /** 无有效报告时为 null */
        private Double avgQcScore;
    }

    /** 高频质控缺陷汇总项。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TopQcIssueItem {
        private String ruleCode;
        private String title;
        private String issueSource;
        private String severity;
        private long totalCount;
        private long openCount;
    }

    /** 每日系统运行趋势项。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailySystemTrendItem {
        private String date;
        private long analysisCount;
        private long chatCount;
        private long failLogCount;
    }

    /** 医生在管工作量统计项。 */
    @Data
    public static class DoctorWorkloadItem {
        private Long userId;
        private String username;
        private String realName;
        private String department;
        private Integer status;
        private long patientCount;
        private long recordCount;
        private long reviewedCount;
        private double archiveRate;
        /** 无有效报告时为 null */
        private Double avgQcScore;
    }

    /** 最新失败操作日志速览项。 */
    @Data
    public static class RecentFailLogItem {
        private Long id;
        private String requestId;
        private String username;
        private String module;
        private String action;
        private String httpMethod;
        private String requestUri;
        private String status;
        private Integer costMs;
        private String errorMsg;
        private LocalDateTime createdAt;
    }
}
