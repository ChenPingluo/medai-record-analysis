package com.medai.dto.analysis;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 模型发送前脱敏输入预览 VO（供前端分析页展示实际外发内容、脱敏项与生效模型来源）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModelInputPreviewVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long recordId;
    private Long versionId;
    private Integer versionNo;
    private boolean mockEnabled;
    private String modelName;
    /** 模型来源编码：TEMPLATE / ENV / DEFAULT */
    private String modelSource;
    /** 模型来源中文说明 */
    private String modelSourceLabel;
    private String templateName;
    private String precedenceRule;
    /** 脱敏处理总项数 */
    private int redactedCount;
    /** 脱敏规则命中说明列表 */
    private List<String> redactions;
    /** 实际发送给模型的脱敏 User Message 预览文本 */
    private String previewText;
}
