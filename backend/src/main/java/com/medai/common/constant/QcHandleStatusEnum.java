package com.medai.common.constant;

/**
 * 质控问题处置状态枚举（对应 qc_issue.handle_status）。
 */
public enum QcHandleStatusEnum {

    /** 待处理 */
    OPEN("待处理"),
    /** 已确认 */
    CONFIRMED("已确认"),
    /** 已忽略 */
    IGNORED("已忽略"),
    /** 已修订 */
    FIXED("已修订");

    private final String label;

    QcHandleStatusEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
