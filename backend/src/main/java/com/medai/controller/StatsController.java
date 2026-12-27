package com.medai.controller;

import com.medai.common.result.Result;
import com.medai.dto.stats.WorkbenchStatsVO;
import com.medai.service.StatsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作台统计看板控制器（成员 D）。
 */
@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService statsService;

    /**
     * 构造工作台统计控制器。
     *
     * @param statsService 工作台统计业务服务
     */
    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    /**
     * 获取当前登录人角色可见范围内的工作台统计数据。
     *
     * @return KPI、风险分布、科室统计、近 7 日趋势与待办病历列表
     */
    @GetMapping("/workbench")
    public Result<WorkbenchStatsVO> getWorkbenchStats() {
        return Result.ok(statsService.getWorkbenchStats());
    }
}
