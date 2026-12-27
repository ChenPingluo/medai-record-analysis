package com.medai.dto.user;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serializable;

/**
 * 启用/禁用用户状态请求参数。
 */
@Data
public class UpdateUserStatusReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标状态：1 启用，0 禁用 */
    @NotNull(message = "状态不能为空")
    @Min(value = 0, message = "状态只能为0或1")
    @Max(value = 1, message = "状态只能为0或1")
    private Integer status;
}
