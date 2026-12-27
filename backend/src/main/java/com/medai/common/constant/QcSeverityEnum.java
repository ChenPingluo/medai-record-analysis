package com.medai.common.constant;

/**
 * 质控问题严重度枚举（对应 qc_issue.severity）。
 */
public enum QcSeverityEnum {

    /** 严重缺陷 */
    HIGH("严重"),
    /** 中度缺陷 */
    MEDIUM("中度"),
    /** 一般提醒 */
    LOW("提醒");

    private final String label;

    QcSeverityEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
