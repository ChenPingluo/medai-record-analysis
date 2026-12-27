package com.medai.common.context;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 当前登录用户会话信息（存于 ThreadLocal，由 JwtAuthInterceptor 注入与清理）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginUser implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 用户主键 ID */
    private Long userId;
    /** 登录账号 */
    private String username;
    /** 真实姓名 */
    private String realName;
    /** 所属科室 */
    private String department;
    /** 角色编码：ADMIN / DOCTOR */
    private String role;
}
