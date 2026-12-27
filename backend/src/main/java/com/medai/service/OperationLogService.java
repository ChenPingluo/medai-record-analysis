package com.medai.service;

import com.medai.common.result.PageResult;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.dto.log.OperationLogVO;

/**
 * 操作与异常日志查询服务接口（成员 A：仅管理员可访问）。
 */
public interface OperationLogService {

    /**
     * 按操作人、模块、状态、时间范围分页查询操作日志。
     *
     * @param query 日志查询条件
     * @return 操作日志分页结果
     */
    PageResult<OperationLogVO> pageLogs(OperationLogQueryReq query);
}
