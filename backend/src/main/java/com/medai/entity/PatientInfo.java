package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 患者档案实体（对应表 patient_info，支持逻辑删除）。
 */
@Data
@TableName("patient_info")
public class PatientInfo implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 患者主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 患者业务编号（如 PT202612270001） */
    private String patientNo;
    /** 患者姓名 */
    private String name;
    /** 性别：MALE / FEMALE / UNKNOWN */
    private String gender;
    /** 年龄 */
    private Integer age;
    /** 联系电话（接口返回默认脱敏） */
    private String phone;
    /** 身份证号（接口返回默认脱敏） */
    private String idCard;
    /** 过敏史 */
    private String allergyHistory;
    /** 既往病史备注 */
    private String pastHistory;
    /** 建档医生 ID（数据归属隔离依据） */
    private Long creatorId;
    /** 逻辑删除：0 正常，1 已删除 */
    @TableLogic
    private Integer deleted = 0;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
