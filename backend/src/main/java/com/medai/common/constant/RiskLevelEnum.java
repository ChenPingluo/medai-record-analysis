package com.medai.common.constant;

/**
 * 风险等级枚举（对应 analysis_report.risk_level 与 medical_record.latest_risk_level）。
 */
public enum RiskLevelEnum {

    /** 低风险 */
    LOW("低风险"),
    /** 中风险 */
    MEDIUM("中风险"),
    /** 高风险 */
    HIGH("高风险");

    private final String label;

    RiskLevelEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
