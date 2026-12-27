package com.medai.dto.record;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * 新建病历请求参数（成员 B）。
 */
@Data
public class CreateRecordReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 关联患者 ID（必填） */
    @NotNull(message = "请选择患者")
    private Long patientId;

    /** 就诊科室（必填） */
    @NotBlank(message = "就诊科室不能为空")
    @Size(max = 50, message = "就诊科室长度不能超过50个字符")
    private String department;

    /** 就诊类型：OUTPATIENT / INPATIENT / EMERGENCY，默认 OUTPATIENT */
    @Pattern(regexp = "^(OUTPATIENT|INPATIENT|EMERGENCY)$", message = "就诊类型取值不合法")
    private String visitType;

    /** 就诊日期（yyyy-MM-dd） */
    @NotNull(message = "请选择就诊日期")
    private LocalDate visitDate;

    /** 病历标题 */
    @NotBlank(message = "病历标题不能为空")
    @Size(max = 120, message = "病历标题长度不能超过120个字符")
    private String title;

    /** 病历原文 */
    @NotBlank(message = "病历原文不能为空")
    private String rawContent;

    /** 来源：MANUAL / FILE_UPLOAD，默认 MANUAL */
    private String sourceType;

    /** 上传原文件名（文件上传解析时可选传入） */
    @Size(max = 255, message = "文件名长度不能超过255个字符")
    private String fileName;
}
