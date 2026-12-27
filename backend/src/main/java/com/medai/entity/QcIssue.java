package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 病历质控问题实体（对应表 qc_issue，成员 D 维护，C 通过 QcEvaluateService 触发写入）。
 */
@Data
@TableName("qc_issue")
public class QcIssue implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 质控问题主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联分析报告 ID */
    private Long reportId;
    /** 关联病历 ID（冗余便于按病历统计） */
    private Long recordId;
    /** 关联病历版本 ID */
    private Long versionId;
    /** 质控规则编码 */
    private String ruleCode;
    /** 来源：RULE / AI */
    private String issueSource;
    /** 严重度：HIGH / MEDIUM / LOW */
    private String severity;
    /** 质控问题标题 */
    private String title;
    /** 详细缺陷说明与整改建议 */
    private String description;
    /** 关联病历原文摘录 */
    private String evidenceQuote;
    /** 原文起始偏移（-1 表示未定位） */
    private Integer startOffset;
    /** 原文结束偏移 */
    private Integer endOffset;
    /** 处置状态：OPEN / CONFIRMED / IGNORED / FIXED */
    private String handleStatus;
    /** 医生处置说明 */
    private String handleNote;
    /** 处置医生 ID */
    private Long handledBy;
    /** 处置时间 */
    private LocalDateTime handledAt;
    /** 创建时间 */
    private LocalDateTime createdAt;
}
