package com.medai.controller;

import com.medai.common.annotation.RequireAdmin;
import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.dto.log.OperationLogVO;
import com.medai.service.OperationLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作与异常日志审计控制器（成员 A：类级 @RequireAdmin，仅管理员可查询）。
 */
@RequireAdmin
@RestController
@RequestMapping("/api/logs")
public class OperationLogController {

    private final OperationLogService operationLogService;

    /**
     * 构造日志控制器。
     *
     * @param operationLogService 操作日志查询服务
     */
    public OperationLogController(OperationLogService operationLogService) {
        this.operationLogService = operationLogService;
    }

    /**
     * 分页查询操作与异常日志（支持操作人、模块、状态、时间范围筛选）。
     */
    @GetMapping("")
    public Result<PageResult<OperationLogVO>> pageLogs(
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "10") Long pageSize,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime) {
        OperationLogQueryReq query = new OperationLogQueryReq();
        query.setPageNum(pageNum);
        query.setPageSize(pageSize);
        query.setUsername(username);
        query.setModule(module);
        query.setStatus(status);
        query.setStartTime(startTime);
        query.setEndTime(endTime);
        return Result.ok(operationLogService.pageLogs(query));
    }
}
