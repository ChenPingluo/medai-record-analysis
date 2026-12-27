package com.medai.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 修改个人资料请求参数：仅允许修改当前登录人自己的基础资料。
 */
@Data
public class UpdateProfileReq implements Serializable {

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

    /** 联系电话（传 null 或含 * 的脱敏回显值时后端保留原号码） */
    @Size(max = 20, message = "手机号长度不能超过20位")
    private String phone;
}
