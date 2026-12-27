package com.medai.dto.auth;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户公开信息响应对象：绝不包含 passwordHash，手机号默认脱敏展示。
 */
@Data
public class UserInfoVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 用户主键 ID */
    private Long id;
    /** 登录账号 */
    private String username;
    /** 真实姓名 */
    private String realName;
    /** 所属科室 */
    private String department;
    /** 职称 */
    private String title;
    /** 脱敏后的联系电话 */
    private String phone;
    /** 角色：ADMIN / DOCTOR */
    private String role;
    /** 状态：1 启用，0 禁用 */
    private Integer status;
    /** 创建时间（全局序列化为 yyyy-MM-dd HH:mm:ss） */
    private LocalDateTime createdAt;
}
