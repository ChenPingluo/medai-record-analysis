package com.medai.common.constant;

/**
 * 质控问题来源枚举（对应 qc_issue.issue_source）。
 */
public enum QcIssueSourceEnum {

    /** 确定性规则引擎检出 */
    RULE("规则引擎"),
    /** DeepSeek 语义质控检出 */
    AI("AI 语义质控");

    private final String label;

    QcIssueSourceEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
