package com.medai.dto.admin.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 在用患者归属纠正前概览视图对象（管理员专属）。
 */
@Data
public class PatientOwnershipSummaryVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 患者 ID */
    private Long patientId;
    /** 患者编号 */
    private String patientNo;
    /** 患者姓名 */
    private String patientName;
    /** 当前归属账号 ID */
    private Long currentOwnerId;
    /** 当前归属账号姓名 */
    private String currentOwnerName;
    /** 当前归属账号角色（ADMIN / DOCTOR 或为空表示账号缺失） */
    private String currentOwnerRole;
    /** 当前归属账号状态（1 启用 / 0 禁用） */
    private Integer currentOwnerStatus;
    /** 该患者名下全部在用病历数 */
    private long activeRecordCount;
    /** 其中主管医生与患者当前归属一致、将随患者一并纠正的在用病历数 */
    private long sameOwnerActiveRecordCount;
    /** 其中主管医生与患者当前归属不一致、需人工核对的冲突病历数 */
    private long otherDoctorActiveRecordCount;
    /** 其中处于 ANALYZING（分析中）状态的在用病历数 */
    private long analyzingRecordCount;
    /** 排除的已逻辑删除病历数（仅展示，不随纠正变更） */
    private long deletedRecordCount;
}
