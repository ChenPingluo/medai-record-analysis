package com.medai.dto.record;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 病历列表项响应对象（成员 B，字段名与 docs/05 §3.3 严格一致）。
 */
@Data
public class RecordListItemVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 病历主键 ID */
    private Long id;
    /** 病历业务编号 */
    private String recordNo;
    /** 患者 ID */
    private Long patientId;
    /** 患者姓名 */
    private String patientName;
    /** 患者性别 */
    private String patientGender;
    /** 患者年龄 */
    private Integer patientAge;
    /** 主管医生 ID */
    private Long doctorId;
    /** 主管医生姓名 */
    private String doctorName;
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
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
