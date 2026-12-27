package com.medai.dto.review;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Markdown 报告导出结果 VO（成员 D）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExportMarkdownVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String fileName;
    private String content;
}
