package com.medai.dto.admin.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.io.Serializable;

/**
 * 纠正非医生账号名下在用患者归属请求体（管理员专属）。
 */
@Data
public class AssignPatientOwnerReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标接管医生 ID（必须为启用状态的 DOCTOR） */
    @NotNull(message = "接管医生 ID 必须为正整数")
    @Positive(message = "接管医生 ID 必须为正整数")
    private Long targetDoctorId;

    /** 打开弹窗时看到的原归属账号 ID（乐观并发校验，防覆盖） */
    @NotNull(message = "原归属账号 ID 必须为正整数")
    @Positive(message = "原归属账号 ID 必须为正整数")
    private Long expectedCurrentOwnerId;

    /** 预览看到的同归属待同步纠正的在用病历数量（乐观并发校验） */
    @NotNull(message = "预览在用病历数量不能为负数")
    @Min(value = 0, message = "预览在用病历数量不能为负数")
    private Long expectedActiveRecordCount;

    /** 纠正原因（仅允许：历史归属纠正、建档纠正、其他） */
    @NotBlank(message = "纠正原因仅允许：历史归属纠正、建档纠正、其他")
    private String reason;
}
