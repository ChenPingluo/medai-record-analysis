package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 分析与复核报告实体（对应表 analysis_report；C 生成，D 复核）。
 *
 * <p>structuredJson / diagnosisJson / suggestionsJson / revisedStructuredJson 以 String 存取 JSON 文本。</p>
 */
@Data
@TableName("analysis_report")
public class AnalysisReport implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 报告主键 ID（即 reportId） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联病历 ID */
    private Long recordId;
    /** 关联病历版本 ID */
    private Long versionId;
    /** 所用 Prompt 模板 ID */
    private Long templateId;
    /** 来源：REAL / MOCK */
    private String source;
    /** 实际调用模型名 */
    private String modelName;
    /** 报告状态：PENDING_REVIEW / REVIEWED / SUPERSEDED */
    private String status;
    /** 综合风险等级：LOW / MEDIUM / HIGH */
    private String riskLevel;
    /** 风险判定依据 */
    private String riskReason;
    /** 100~200 字精炼病情摘要 */
    private String summary;
    /** 结构化信息抽取 JSON（含原文溯源偏移） */
    private String structuredJson;
    /** 疑似诊断列表 JSON */
    private String diagnosisJson;
    /** 检查、用药注意与随访建议 JSON */
    private String suggestionsJson;
    /** 质控综合评分（0~100） */
    private Integer qcSummaryScore;
    /** DeepSeek 原始返回文本 */
    private String rawAiResponse;
    /** 本次分析耗时（毫秒） */
    private Integer durationMs;
    /** 复核医生 ID */
    private Long reviewedBy;
    /** 复核归档时间 */
    private LocalDateTime reviewedAt;
    /** 医生人工复核意见 */
    private String doctorComment;
    /** 医生人工修正后的结构化内容 JSON */
    private String revisedStructuredJson;
    /** 触发分析的用户 ID */
    private Long createdBy;
    /** 生成时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
