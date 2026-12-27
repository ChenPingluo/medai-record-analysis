package com.medai.common.constant;

/**
 * 分析报告状态枚举（对应 analysis_report.status）。
 */
public enum ReportStatusEnum {

    /** 待复核 */
    PENDING_REVIEW("待复核"),
    /** 已复核归档 */
    REVIEWED("已复核归档"),
    /** 已被新版本分析替代 */
    SUPERSEDED("已被新分析替代");

    private final String label;

    ReportStatusEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
