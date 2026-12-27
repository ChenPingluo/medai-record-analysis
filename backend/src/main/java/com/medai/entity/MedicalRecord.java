package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 病历主表实体（对应表 medical_record，支持逻辑删除）。
 */
@Data
@TableName("medical_record")
public class MedicalRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 病历主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 病历编号（如 MR202612270001） */
    private String recordNo;
    /** 关联患者 ID */
    private Long patientId;
    /** 主管医生 ID（数据归属隔离依据） */
    private Long doctorId;
    /** 就诊科室 */
    private String department;
    /** 就诊类型：OUTPATIENT / INPATIENT / EMERGENCY */
    private String visitType;
    /** 就诊日期 */
    private LocalDate visitDate;
    /** 病历标题 */
    private String title;
    /** 当前最新版本 ID */
    private Long currentVersionId;
    /** 当前最新版本号 */
    private Integer currentVersionNo;
    /** 最新有效分析报告 ID */
    private Long latestReportId;
    /** 最新风险等级：LOW / MEDIUM / HIGH */
    private String latestRiskLevel;
    /** 病历状态：DRAFT / ANALYZING / PENDING_REVIEW / REVIEWED / FAILED */
    private String status;
    /** 逻辑删除：0 正常，1 已删除 */
    @TableLogic
    private Integer deleted = 0;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
