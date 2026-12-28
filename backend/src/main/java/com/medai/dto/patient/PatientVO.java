package com.medai.dto.patient;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 患者档案响应视图对象（phone 与 idCard 已脱敏）。
 */
@Data
public class PatientVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 患者主键 ID */
    private Long id;
    /** 患者业务编号 */
    private String patientNo;
    /** 患者姓名 */
    private String name;
    /** 性别：MALE / FEMALE / UNKNOWN */
    private String gender;
    /** 年龄 */
    private Integer age;
    /** 脱敏手机号 */
    private String phone;
    /** 脱敏身份证号 */
    private String idCard;
    /** 过敏史 */
    private String allergyHistory;
    /** 既往病史 */
    private String pastHistory;
    /** 建档/归属医生 ID */
    private Long creatorId;
    /** 建档/归属医生姓名 */
    private String creatorName;
    /** 当前归属账号角色（DOCTOR / ADMIN，用于识别历史非医生遗留档案） */
    private String creatorRole;
    /** 当前归属账号状态（1 启用 / 0 禁用） */
    private Integer creatorStatus;
    /** 名下未删除病历数量 */
    private Long recordCount;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
