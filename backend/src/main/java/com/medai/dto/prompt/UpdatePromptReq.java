package com.medai.dto.prompt;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 修改 Prompt 模板请求 DTO（对齐 docs/05 §4.4）。
 */
@Data
public class UpdatePromptReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 模板名称 */
    @NotBlank(message = "模板名称不能为空")
    @Size(max = 100, message = "模板名称最长100字")
    private String name;

    /** System 提示词正文 */
    @NotBlank(message = "提示词内容不能为空")
    private String systemPrompt;

    /** 模型名称（可选，为空保留原值） */
    @Size(max = 50, message = "模型名称最长50字")
    private String modelName;

    /** 采样温度 0.0~1.0（可选，为空保留原值） */
    @DecimalMin(value = "0.0", message = "温度不能小于0")
    @DecimalMax(value = "1.0", message = "温度不能大于1")
    private BigDecimal temperature;

    /** 状态：1 启用，0 禁用（可空表示不修改） */
    @Min(value = 0, message = "状态只能为0或1")
    @Max(value = 1, message = "状态只能为0或1")
    private Integer status;
}
