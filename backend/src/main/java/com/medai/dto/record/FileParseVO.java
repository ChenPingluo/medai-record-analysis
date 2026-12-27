package com.medai.dto.record;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 病历文件解析响应对象（成员 B）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FileParseVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 原始上传文件名 */
    private String fileName;
    /** 提取文本字符数 */
    private Integer charCount;
    /** 提取出的病历文本 */
    private String extractedText;
}
