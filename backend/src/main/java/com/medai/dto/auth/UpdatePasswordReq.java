package com.medai.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 修改个人密码请求参数：需校验原密码正确且新密码长度为 6~32 位。
 */
@Data
public class UpdatePasswordReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 原密码 */
    @NotBlank(message = "原密码不能为空")
    private String oldPassword;

    /** 新密码 */
    @NotBlank(message = "新密码不能为空")
    @Size(min = 6, max = 32, message = "新密码长度须为6~32位")
    private String newPassword;
}
