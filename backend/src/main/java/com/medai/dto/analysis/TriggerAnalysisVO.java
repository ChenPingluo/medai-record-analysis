package com.medai.dto.analysis;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 触发智能分析成功响应 VO（对齐 docs/05 §4.1）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TriggerAnalysisVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 新生成的分析报告 ID */
    private Long reportId;
    /** 所属病历 ID */
    private Long recordId;
    /** 本次分析的病历版本 ID */
    private Long versionId;
    /** 报告状态（成功后为 PENDING_REVIEW） */
    private String status;
    /** 综合风险等级：LOW / MEDIUM / HIGH */
    private String riskLevel;
    /** 病历质控综合得分（0~100） */
    private Integer qcSummaryScore;
    /** 精炼病情摘要 */
    private String summary;
    /** 分析来源：REAL / MOCK */
    private String source;
    /** 实际调用模型名称 */
    private String modelName;
    /** 分析耗时（毫秒） */
    private Integer durationMs;
}
