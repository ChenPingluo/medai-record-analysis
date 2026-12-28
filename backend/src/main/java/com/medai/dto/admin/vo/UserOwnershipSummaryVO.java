package com.medai.dto.admin.vo;

import lombok.Data;

/**
 * 医生名下可交接数据概览 VO。
 */
@Data
public class UserOwnershipSummaryVO {

    /** 医生用户 ID */
    private Long userId;
    /** 登录账号 */
    private String username;
    /** 真实姓名 */
    private String realName;
    /** 所属科室 */
    private String department;
    /** 账号状态（1启用 0禁用） */
    private Integer status;
    /** 在用患者数（deleted = 0） */
    private Long activePatientCount;
    /** 在用病历数（deleted = 0） */
    private Long activeRecordCount;
    /** 已删除患者数（不参与交接） */
    private Long deletedPatientCount;
    /** 已删除病历数（不参与交接） */
    private Long deletedRecordCount;
    /** 处于 ANALYZING 状态的在用病历数 */
    private Long analyzingRecordCount;
    /** 归属异常冲突病历数（两类异常并集去重） */
    private Long ownershipConflictCount;
}
