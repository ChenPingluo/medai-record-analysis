package com.medai.dto.admin.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 在用患者归属纠正结果视图对象。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AssignPatientOwnerVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 患者 ID */
    private Long patientId;
    /** 原归属账号 ID */
    private Long oldOwnerId;
    /** 原归属账号姓名 */
    private String oldOwnerName;
    /** 目标接管医生 ID */
    private Long targetDoctorId;
    /** 目标接管医生姓名 */
    private String targetDoctorName;
    /** 一并纠正主管医生的在用病历数量 */
    private int reassignedRecordCount;
    /** 纠正原因 */
    private String reason;
}
