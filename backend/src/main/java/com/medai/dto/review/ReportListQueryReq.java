package com.medai.dto.review;

import lombok.Data;

import java.io.Serializable;

/**
 * 历史报告分页查询条件 DTO（成员 D）。
 */
@Data
public class ReportListQueryReq implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long pageNum = 1L;
    private Long pageSize = 10L;
    private Long recordId;
    private String riskLevel;
    private String status;
    private String keyword;
}
