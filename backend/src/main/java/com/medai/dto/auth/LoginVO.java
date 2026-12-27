package com.medai.dto.auth;

import lombok.Data;

import java.io.Serializable;

/**
 * 登录成功响应对象：包含 JWT 令牌、有效期秒数与当前用户信息。
 */
@Data
public class LoginVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** JWT 访问令牌（前端通过 Authorization: Bearer <token> 携带） */
    private String token;
    /** 令牌有效期（秒） */
    private Long expiresIn;
    /** 当前登录用户信息（不含密码哈希） */
    private UserInfoVO user;
}
