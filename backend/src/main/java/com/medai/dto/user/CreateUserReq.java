package com.medai.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 新增系统用户请求参数（仅管理员可操作）。
 */
@Data
public class CreateUserReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 登录账号（唯一） */
    @NotBlank(message = "用户名不能为空")
    @Size(min = 3, max = 50, message = "用户名长度须为3~50位")
    private String username;

    /** 初始登录密码 */
    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度须为6~32位")
    private String password;

    /** 真实姓名 */
    @NotBlank(message = "姓名不能为空")
    @Size(max = 50, message = "姓名长度不能超过50位")
    private String realName;

    /** 所属科室（为空时默认“全科”） */
    @Size(max = 50, message = "科室长度不能超过50位")
    private String department;

    /** 职称（为空时默认“主治医师”） */
    @Size(max = 50, message = "职称长度不能超过50位")
    private String title;

    /** 联系电话 */
    @Size(max = 20, message = "手机号长度不能超过20位")
    private String phone;

    /** 角色：ADMIN / DOCTOR（为空时默认 DOCTOR） */
    @Pattern(regexp = "^(ADMIN|DOCTOR)$", message = "角色只能为 ADMIN 或 DOCTOR")
    private String role;
}
