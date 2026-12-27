package com.medai.common.constant;

/**
 * 就诊类型枚举（对应 medical_record.visit_type）。
 */
public enum VisitTypeEnum {

    /** 门诊 */
    OUTPATIENT("门诊"),
    /** 住院 */
    INPATIENT("住院"),
    /** 急诊 */
    EMERGENCY("急诊");

    private final String label;

    VisitTypeEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
