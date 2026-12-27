package com.medai.common.constant;

/**
 * 患者性别枚举（对应 patient_info.gender）。
 */
public enum GenderEnum {

    /** 男性 */
    MALE("男"),
    /** 女性 */
    FEMALE("女"),
    /** 未知/未说明 */
    UNKNOWN("未知");

    private final String label;

    GenderEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
