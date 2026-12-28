package com.medai.dto.admin.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 回收站已删除患者分页列表项 VO（手机号与身份证号默认脱敏）。
 */
@Data
public class DeletedPatientVO {

    /** 患者 ID */
    private Long id;
    /** 患者业务编号 */
    private String patientNo;
    /** 患者姓名 */
    private String name;
    /** 性别 */
    private String gender;
    /** 年龄 */
    private Integer age;
    /** 脱敏手机号 */
    private String phone;
    /** 脱敏身份证号 */
    private String idCard;
    /** 当前归属医生 ID */
    private Long creatorId;
    /** 当前归属医生姓名 */
    private String creatorName;
    /** 该患者名下已逻辑删除的病历数 */
    private Long deletedRecordCount;
    /** 逻辑删除时间（取 updated_at） */
    private LocalDateTime deletedAt;
}
