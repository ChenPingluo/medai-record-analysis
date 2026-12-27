package com.medai.dto.record;

import lombok.Data;

import java.io.Serializable;

/**
 * 病历分页查询参数（成员 B）。
 */
@Data
public class RecordQueryReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 页码（默认 1） */
    private Long pageNum = 1L;
    /** 每页大小（默认 10） */
    private Long pageSize = 10L;
    /** 关键字（病历号 / 标题 / 患者姓名） */
    private String keyword;
    /** 就诊科室精确筛选 */
    private String department;
    /** 病历状态筛选 */
    private String status;
    /** 最新风险等级筛选 */
    private String riskLevel;
    /** 指定患者 ID 筛选 */
    private Long patientId;
}
