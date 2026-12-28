package com.medai.dto.admin.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 回收站已删除病历分页列表项 VO。
 */
@Data
public class DeletedRecordVO {

    /** 病历 ID */
    private Long id;
    /** 病历编号 */
    private String recordNo;
    /** 病历标题 */
    private String title;
    /** 所属患者 ID */
    private Long patientId;
    /** 所属患者姓名 */
    private String patientName;
    /** 所属患者当前是否同样处于逻辑删除状态 */
    private Boolean patientDeleted;
    /** 原主管医生 ID */
    private Long doctorId;
    /** 原主管医生姓名 */
    private String doctorName;
    /** 就诊科室 */
    private String department;
    /** 就诊类型 */
    private String visitType;
    /** 就诊日期 */
    private LocalDate visitDate;
    /** 病历原状态 */
    private String status;
    /** 最新风险等级 */
    private String latestRiskLevel;
    /** 逻辑删除时间（取 updated_at） */
    private LocalDateTime deletedAt;
}
