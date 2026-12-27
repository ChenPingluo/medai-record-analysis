package com.medai.service;

import com.medai.dto.record.FileParseVO;
import org.springframework.web.multipart.MultipartFile;

/**
 * 病历文件解析服务接口（成员 B）。
 *
 * <p>支持 .txt（UTF-8 / GBK 自适应）、.pdf（PDFBox）与 .docx（POI）文本提取。</p>
 */
public interface FileParseService {

    /**
     * 解析上传的病历文件并提取纯文本。
     *
     * @param file 上传文件（大小不超过 10MB，扩展名为 txt/pdf/docx）
     * @return 解析结果（原始文件名、字符数、提取文本）
     * @throws com.medai.common.exception.BusinessException 400 文件为空、超限、格式非法、解析失败或无有效文字
     */
    FileParseVO parseFile(MultipartFile file);
}
