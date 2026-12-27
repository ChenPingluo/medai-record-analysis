package com.medai.dto.review;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 历史报告台账列表项 VO（成员 D，字段严格对齐 docs/05 §5.3）。
 */
@Data
public class ReportListItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long reportId;
    private Long recordId;
    private String recordNo;
    private String recordTitle;
    private Long versionId;
    private Integer versionNo;
    private String patientName;
    /** 分析来源：REAL / MOCK */
    private String source;
    private String riskLevel;
    private Integer qcSummaryScore;
    /** 报告状态：PENDING_REVIEW / REVIEWED / SUPERSEDED */
    private String status;
    /** 当前是否允许复核归档（仅匹配当前版本、最新有效报告且双表均为 PENDING_REVIEW 时为 true） */
    private Boolean reviewable;
    private Integer durationMs;
    private String reviewedByName;
    private LocalDateTime createdAt;
}
