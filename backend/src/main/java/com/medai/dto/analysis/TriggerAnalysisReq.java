package com.medai.dto.analysis;

import lombok.Data;

import java.io.Serializable;

/**
 * 触发 DeepSeek 智能分析请求 DTO。
 *
 * <p>confirmed=false 时若目标版本已存在非替代报告，后端返回 409 供前端二次确认。</p>
 */
@Data
public class TriggerAnalysisReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 指定使用的 Prompt 模板 ID（可选，为空时使用默认启用模板） */
    private Long templateId;

    /** 重复分析确认标志（默认 false） */
    private Boolean confirmed = false;
}
