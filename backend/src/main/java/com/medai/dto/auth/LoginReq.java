package com.medai.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * 用户登录请求参数（成员 A：认证模块）。
 */
@Data
public class LoginReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 登录账号 */
    @NotBlank(message = "用户名不能为空")
    private String username;

    /** 登录密码（明文传输由 HTTPS/内网保障，服务端 BCrypt 比对） */
    @NotBlank(message = "密码不能为空")
    private String password;
}
