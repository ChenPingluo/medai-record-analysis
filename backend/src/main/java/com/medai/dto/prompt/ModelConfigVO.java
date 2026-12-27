package com.medai.dto.prompt;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 当前生效的 DeepSeek 模型配置概览 VO（供 Prompt 模板管理页展示优先级与来源）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModelConfigVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private boolean mockEnabled;
    private String modelName;
    /** 模型来源编码：TEMPLATE / ENV / DEFAULT */
    private String modelSource;
    /** 模型来源中文说明 */
    private String modelSourceLabel;
    private Long templateId;
    private String templateName;
    private String envModel;
    private String precedenceRule;
}
