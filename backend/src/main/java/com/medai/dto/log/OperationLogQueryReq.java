package com.medai.dto.log;

import lombok.Data;

import java.io.Serializable;

/**
 * 操作日志分页查询条件封装（时间条件兼容日期与日期时间字符串）。
 */
@Data
public class OperationLogQueryReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前页码（默认 1） */
    private Long pageNum;
    /** 每页大小（默认 10，最大 100） */
    private Long pageSize;
    /** 操作人账号（模糊匹配） */
    private String username;
    /** 功能模块名（模糊匹配） */
    private String module;
    /** 执行结果状态：SUCCESS / FAIL */
    private String status;
    /** 开始时间（yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss 或 ISO） */
    private String startTime;
    /** 结束时间（yyyy-MM-dd 时自动补至当日 23:59:59） */
    private String endTime;
}
