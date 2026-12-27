package com.medai.dto.patient;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 修改患者档案请求参数（成员 B）。
 *
 * <p>phone / idCard 若为 null 或包含 *（脱敏值），后端保留原号码不覆盖。</p>
 */
@Data
public class UpdatePatientReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 患者姓名（必填） */
    @NotBlank(message = "患者姓名不能为空")
    @Size(max = 50, message = "患者姓名长度不能超过50个字符")
    private String name;

    /** 性别：MALE / FEMALE / UNKNOWN */
    @Pattern(regexp = "^(MALE|FEMALE|UNKNOWN)$", message = "性别取值不合法")
    private String gender;

    /** 年龄（0~150） */
    @Min(value = 0, message = "年龄不能小于0")
    @Max(value = 150, message = "年龄不能超过150")
    private Integer age;

    /** 联系电话（null 或脱敏值不覆盖） */
    @Size(max = 20, message = "手机号长度不能超过20个字符")
    private String phone;

    /** 身份证号（null 或脱敏值不覆盖） */
    @Size(max = 32, message = "身份证号长度不能超过32个字符")
    private String idCard;

    /** 过敏史 */
    @Size(max = 500, message = "过敏史长度不能超过500个字符")
    private String allergyHistory;

    /** 既往病史 */
    @Size(max = 1000, message = "既往史长度不能超过1000个字符")
    private String pastHistory;
}
