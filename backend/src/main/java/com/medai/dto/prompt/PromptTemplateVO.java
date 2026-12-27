package com.medai.dto.prompt;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Prompt 模板响应 VO。
 */
@Data
public class PromptTemplateVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String templateCode;
    private String name;
    private String systemPrompt;
    private String modelName;
    private BigDecimal temperature;
    /** 是否默认：1 是，0 否 */
    private Integer isDefault;
    /** 状态：1 启用，0 禁用 */
    private Integer status;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
