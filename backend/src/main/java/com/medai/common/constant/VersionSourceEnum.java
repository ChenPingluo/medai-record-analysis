package com.medai.common.constant;

/**
 * 病历版本来源枚举（对应 medical_record_version.source_type）。
 */
public enum VersionSourceEnum {

    /** 手动录入 */
    MANUAL("手动录入"),
    /** 文件上传解析 */
    FILE_UPLOAD("文件解析");

    private final String label;

    VersionSourceEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
