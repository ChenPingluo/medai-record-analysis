package com.medai.dto.admin.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 批量交接医生名下在用数据请求 DTO。
 */
@Data
public class TransferUserDataReq {

    /** 目标接收医生 ID（必须为启用状态的其他 DOCTOR） */
    @NotNull(message = "请选择接收医生")
    @Positive(message = "接收医生 ID 必须为正整数")
    private Long targetUserId;

    /** 交接原因：仅允许 离职 / 调岗 / 停用 / 其他 */
    @NotBlank(message = "请选择交接原因")
    @Pattern(regexp = "^(离职|调岗|停用|其他)$", message = "交接原因仅允许：离职、调岗、停用、其他")
    private String reason;

    /** 预览时确认的源医生在用患者数量 */
    @NotNull(message = "缺少预览在用患者数量")
    @Min(value = 0, message = "预览患者数量不能为负数")
    private Integer expectedPatientCount;

    /** 预览时确认的源医生在用病历数量 */
    @NotNull(message = "缺少预览在用病历数量")
    @Min(value = 0, message = "预览病历数量不能为负数")
    private Integer expectedRecordCount;

    /** 是否已确认跨科室或科室缺失交接（默认 false） */
    private Boolean confirmCrossDepartment = Boolean.FALSE;
}
