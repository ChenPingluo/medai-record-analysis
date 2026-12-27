package com.medai.common.constant;

/**
 * 病历状态枚举（对应 medical_record.status）。
 */
public enum RecordStatusEnum {

    /** 待分析（草稿） */
    DRAFT("待分析"),
    /** AI 分析中 */
    ANALYZING("分析中"),
    /** 待医生复核 */
    PENDING_REVIEW("待复核"),
    /** 已复核归档 */
    REVIEWED("已复核归档"),
    /** 分析失败 */
    FAILED("分析失败");

    private final String label;

    RecordStatusEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
