package com.medai.common.constant;

/**
 * 操作日志执行结果状态枚举（对应 sys_operation_log.status）。
 */
public enum LogStatusEnum {

    /** 执行成功 */
    SUCCESS("成功"),
    /** 执行失败 */
    FAIL("失败");

    private final String label;

    LogStatusEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
