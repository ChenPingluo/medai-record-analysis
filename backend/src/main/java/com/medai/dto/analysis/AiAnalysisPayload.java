package com.medai.dto.analysis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * DeepSeek 分析输出对应的 Java DTO 契约（严格对齐 docs/07 §2.2）。
 *
 * <p>startOffset / endOffset / matchStatus 由服务端 TextMatchUtil 统一回填，不要求模型返回。</p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiAnalysisPayload implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 风险等级：LOW / MEDIUM / HIGH */
    private String riskLevel;
    /** 风险判定依据 */
    private String riskReason;
    /** 精炼病情摘要 */
    private String summary;
    /** 结构化抽取信息 */
    private StructuredInfo structured;
    /** 疑似诊断列表 */
    private List<DiagnosisItem> diagnoses;
    /** 临床辅助建议 */
    private ClinicalSuggestions suggestions;
    /** AI 语义质控问题列表 */
    private List<AiQcItem> aiQcIssues;

    /**
     * 带原文溯源的文本字段（用于主诉、症状、既往史、过敏史）。
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EvidenceField implements Serializable {
        private static final long serialVersionUID = 1L;

        private String value;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        /** EXACT / FUZZY / UNMATCHED */
        private String matchStatus = "UNMATCHED";
    }

    /**
     * 异常指标项。
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AbnormalIndicator implements Serializable {
        private static final long serialVersionUID = 1L;

        private String name;
        private String value;
        private String interpretation;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED";
    }

    /**
     * 结构化信息聚合对象。
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StructuredInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        private EvidenceField chiefComplaint;
        private List<EvidenceField> symptoms;
        private List<EvidenceField> pastHistory;
        private EvidenceField allergyHistory;
        private List<AbnormalIndicator> abnormalIndicators;
    }

    /**
     * 疑似诊断项。
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DiagnosisItem implements Serializable {
        private static final long serialVersionUID = 1L;

        private String name;
        /** HIGH / MEDIUM / LOW */
        private String confidence;
        private String basis;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED";
    }

    /**
     * 临床辅助建议（检查、用药注意、随访）。
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ClinicalSuggestions implements Serializable {
        private static final long serialVersionUID = 1L;

        private List<String> furtherExams;
        private List<String> medicationNotes;
        private List<String> followUp;
    }

    /**
     * AI 语义质控问题项。
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AiQcItem implements Serializable {
        private static final long serialVersionUID = 1L;

        private String ruleCode;
        private String severity;
        private String title;
        private String description;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED";
    }
}
