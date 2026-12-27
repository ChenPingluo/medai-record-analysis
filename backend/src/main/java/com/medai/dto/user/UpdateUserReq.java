package com.medai.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 修改用户资料请求参数（不含账号与密码字段）。
 */
@Data
public class UpdateUserReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 真实姓名 */
    @NotBlank(message = "姓名不能为空")
    @Size(max = 50, message = "姓名长度不能超过50位")
    private String realName;

    /** 所属科室 */
    @Size(max = 50, message = "科室长度不能超过50位")
    private String department;

    /** 职称 */
    @Size(max = 50, message = "职称长度不能超过50位")
    private String title;

    /** 联系电话（含 * 的脱敏回显值不会覆盖原号码） */
    @Size(max = 20, message = "手机号长度不能超过20位")
    private String phone;

    /** 角色：ADMIN / DOCTOR（可选，禁止将当前登录管理员自身降级为 DOCTOR） */
    @Pattern(regexp = "^(ADMIN|DOCTOR)$", message = "角色只能为 ADMIN 或 DOCTOR")
    private String role;
}
