package com.medai.service.impl;

import com.medai.entity.AnalysisReport;
import org.springframework.util.StringUtils;

/**
 * 报告读侧统一过滤预置演示值，不回写历史数据。
 * 运行时 MOCK 与 REAL 都保存原始输出，初始化脚本的 MOCK 没有输出，评分和耗时为示例常量。
 */
final class AnalysisReportMetrics {
    private AnalysisReportMetrics() {
    }

    private static boolean isUnverifiedDemo(AnalysisReport report) {
        return "MOCK".equals(report.getSource()) && !StringUtils.hasText(report.getRawAiResponse());
    }

    static Integer score(AnalysisReport report) {
        return isUnverifiedDemo(report) ? null : report.getQcSummaryScore();
    }

    static Integer duration(AnalysisReport report) {
        return isUnverifiedDemo(report) ? null : report.getDurationMs();
    }
}
