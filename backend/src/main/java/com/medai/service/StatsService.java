package com.medai.service;

import com.medai.dto.stats.WorkbenchStatsVO;

/**
 * 工作台统计看板服务接口（成员 D）。
 */
public interface StatsService {

    /**
     * 获取当前登录用户可见范围内的工作台统计数据（KPI、风险分布、科室分布、7日趋势与待办列表）。
     *
     * @return 工作台统计响应对象
     */
    WorkbenchStatsVO getWorkbenchStats();
}
