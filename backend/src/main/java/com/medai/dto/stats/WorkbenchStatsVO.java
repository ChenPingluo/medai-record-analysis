package com.medai.dto.stats;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 工作台统计看板响应 VO（成员 D，结构严格对齐 docs/05 §5.4）。
 *
 * <p>所有计数与均值字段均初始化非空默认值，保证即使为 0 也会完整输出到 JSON。</p>
 */
@Data
public class WorkbenchStatsVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Overview overview = new Overview();
    private List<RiskDistItem> riskDistribution = new ArrayList<>();
    private List<DeptStatItem> departmentStats = new ArrayList<>();
    private List<DailyTrendItem> dailyTrend = new ArrayList<>();
    private List<TodoRecordItem> todoRecords = new ArrayList<>();

    /**
     * 顶部核心 KPI 汇总指标。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Overview implements Serializable {
        private static final long serialVersionUID = 1L;

        private Long totalPatients = 0L;
        private Long totalRecords = 0L;
        private Long draftCount = 0L;
        private Long pendingReviewCount = 0L;
        private Long reviewedCount = 0L;
        private Long highRiskCount = 0L;
        private Double avgQcScore = 100.0;
    }

    /**
     * 风险等级分布项（HIGH / MEDIUM / LOW 三条固定齐全）。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RiskDistItem implements Serializable {
        private static final long serialVersionUID = 1L;

        private String riskLevel;
        private String label;
        private Long count = 0L;
    }

    /**
     * 科室病历量与高风险统计项。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DeptStatItem implements Serializable {
        private static final long serialVersionUID = 1L;

        private String department;
        private Long recordCount = 0L;
        private Long highRiskCount = 0L;
    }

    /**
     * 近 7 日病历新增与智能分析趋势项。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DailyTrendItem implements Serializable {
        private static final long serialVersionUID = 1L;

        /** 日期，格式 yyyy-MM-dd */
        private String date;
        private Long recordCount = 0L;
        private Long analysisCount = 0L;
    }

    /**
     * 待处理与高风险病历快捷条目。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TodoRecordItem implements Serializable {
        private static final long serialVersionUID = 1L;

        private Long recordId;
        private String recordNo;
        private String title;
        private String patientName;
        private String department;
        private String status;
        private String latestRiskLevel;
        private Long latestReportId;
        private LocalDateTime updatedAt;
    }
}
