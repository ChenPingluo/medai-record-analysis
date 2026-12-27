package com.medai.common.constant;

/**
 * 用户角色枚举（对应 sys_user.role）。
 */
public enum RoleEnum {

    /** 管理员 */
    ADMIN("管理员"),
    /** 医生 */
    DOCTOR("医生");

    private final String label;

    RoleEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
