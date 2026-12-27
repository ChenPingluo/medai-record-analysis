package com.medai.dto.patient;

import lombok.Data;

import java.io.Serializable;

/**
 * 患者分页查询参数（成员 B）。
 */
@Data
public class PatientQueryReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 页码（默认第 1 页） */
    private Long pageNum = 1L;

    /** 每页条数（默认 10 条） */
    private Long pageSize = 10L;

    /** 关键字（模糊匹配姓名 / 患者编号 / 手机号） */
    private String keyword;
}
