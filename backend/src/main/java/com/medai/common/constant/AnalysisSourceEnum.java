package com.medai.common.constant;

/**
 * AI 分析/回复来源枚举（对应 analysis_report.source 与 ai_chat_message.source）。
 */
public enum AnalysisSourceEnum {

    /** 真实 DeepSeek API 调用 */
    REAL("DeepSeek 实时"),
    /** 离线 Mock 兜底模拟 */
    MOCK("Mock 演示");

    private final String label;

    AnalysisSourceEnum(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
