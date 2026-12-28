package com.medai.service;

import com.medai.dto.admin.vo.AdminDashboardVO;

/**
 * 后台管理总控台聚合统计服务接口。
 */
public interface AdminDashboardService {

    /**
     * 获取后台管理总控台完整 7 大区块统计数据（北京时间近 7 日口径）。
     *
     * @return 管理端总控台聚合 VO
     */
    AdminDashboardVO getDashboard();
}
