package com.medai.dto.analysis;

import com.medai.entity.QcIssue;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 分析报告完整详情 VO（成员 C 分析页与成员 D 复核页共用，严格对齐 docs/05 §4.2）。
 *
 * <p>不包含患者手机号、身份证号等敏感字段；JSON 字段均由服务端反序列化为结构化对象返回。</p>
 */
@Data
public class AnalysisReportDetailVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 报告 ID */
    private Long reportId;
    /** 病历 ID */
    private Long recordId;
    /** 病历编号 */
    private String recordNo;
    /** 病历标题 */
    private String recordTitle;
    /** 病历版本 ID */
    private Long versionId;
    /** 病历版本号 */
    private Integer versionNo;
    /** 该版本病历原文（原文溯源基准） */
    private String rawContent;
    /** 患者简要信息 */
    private PatientBrief patient;
    /** 分析来源：REAL / MOCK */
    private String source;
    /** 模型名称 */
    private String modelName;
    /** 报告状态：PENDING_REVIEW / REVIEWED / SUPERSEDED */
    private String status;
    /** 风险等级：LOW / MEDIUM / HIGH */
    private String riskLevel;
    /** 风险判定依据 */
    private String riskReason;
    /** 病情摘要 */
    private String summary;
    /** 结构化抽取信息 */
    private AiAnalysisPayload.StructuredInfo structured;
    /** 疑似诊断列表 */
    private List<AiAnalysisPayload.DiagnosisItem> diagnoses;
    /** 临床辅助建议 */
    private AiAnalysisPayload.ClinicalSuggestions suggestions;
    /** 质控综合评分 */
    private Integer qcSummaryScore;
    /** 质控问题列表（按 HIGH → MEDIUM → LOW 排序） */
    private List<QcIssue> qcIssues;
    /** 医生人工修正后的结构化内容（未修正为 null） */
    private Object revisedStructured;
    /** 医生复核意见 */
    private String doctorComment;
    /** 复核医生 ID */
    private Long reviewedBy;
    /** 复核医生姓名 */
    private String reviewedByName;
    /** 复核时间 */
    private LocalDateTime reviewedAt;
    /** 分析耗时（毫秒） */
    private Integer durationMs;
    /** 报告生成时间 */
    private LocalDateTime createdAt;

    /**
     * 患者简要信息（剔除手机号、身份证号等隐私字段）。
     */
    @Data
    public static class PatientBrief implements Serializable {

        private static final long serialVersionUID = 1L;

        private Long id;
        private String name;
        /** 性别：MALE / FEMALE / UNKNOWN */
        private String gender;
        private Integer age;
        private String allergyHistory;
        private String pastHistory;
    }
}
