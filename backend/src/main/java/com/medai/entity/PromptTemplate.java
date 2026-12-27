package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 提示词模板实体（对应表 prompt_template，成员 C 使用，仅管理员维护）。
 */
@Data
@TableName("prompt_template")
public class PromptTemplate implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 模板主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 模板编码（如 MEDICAL_ANALYSIS_V1） */
    private String templateCode;
    /** 模板名称 */
    private String name;
    /** 完整 System Prompt */
    private String systemPrompt;
    /** 默认调用模型名称 */
    private String modelName;
    /** 采样温度（DECIMAL(3,2)） */
    private BigDecimal temperature;
    /** 是否默认模板：1 是，0 否 */
    private Integer isDefault;
    /** 状态：1 启用，0 禁用 */
    private Integer status;
    /** 最后修改人 ID */
    private Long updatedBy;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
