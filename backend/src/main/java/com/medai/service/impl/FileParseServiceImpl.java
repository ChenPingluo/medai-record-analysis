package com.medai.service.impl;

import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.dto.record.FileParseVO;
import com.medai.service.FileParseService;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * 病历文件解析服务实现（成员 B）。
 *
 * <p>支持 .txt（UTF-8 优先、含乱码替换符时回退 GBK）、.pdf（PDFBox）与 .docx（Apache POI）解析。</p>
 */
@Slf4j
@Service
public class FileParseServiceImpl implements FileParseService {

    /** 单文件最大字节数：10MB */
    static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    /** 允许的文件扩展名集合（小写） */
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("txt", "pdf", "docx");
    /** 不支持格式的统一提示 */
    private static final String UNSUPPORTED_MSG = "仅支持 .txt、.pdf、.docx 格式的病历文件";
    /** 无有效文字的统一提示 */
    private static final String EMPTY_TEXT_MSG = "未提取到有效文字（可能是图片扫描版PDF），请手动粘贴文本或上传文字版文档";

    /**
     * {@inheritDoc}
     */
    @Override
    public FileParseVO parseFile(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "文件大小不能超过 10MB");
        }

        String originalFilename = file.getOriginalFilename();
        String extension = resolveExtension(originalFilename);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, UNSUPPORTED_MSG);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            log.warn("读取上传文件流失败: {}", e.getMessage());
            throw new BusinessException(ErrorCode.BAD_REQUEST, "文件读取失败，请重新上传");
        }
        if (bytes.length == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }

        // 按文件扩展名分发解析，解析异常统一转换为 400 业务提示
        String rawText = switch (extension) {
            case "txt" -> parseTxt(bytes);
            case "pdf" -> parsePdf(bytes);
            case "docx" -> parseDocx(bytes);
            default -> throw new BusinessException(ErrorCode.BAD_REQUEST, UNSUPPORTED_MSG);
        };

        // 统一换行符并去除首尾空白，空白内容（如图片扫描件）给出明确引导
        String normalized = rawText == null ? "" : rawText.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (normalized.replaceAll("\\s+", "").isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, EMPTY_TEXT_MSG);
        }
        return new FileParseVO(originalFilename, normalized.length(), normalized);
    }

    /**
     * 提取文件扩展名（最后一个点之后的小写字符串），无合法扩展名时返回空串。
     *
     * @param filename 原始文件名
     * @return 小写扩展名
     */
    String resolveExtension(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        String cleanName = filename.replace('\\', '/');
        int slashIdx = cleanName.lastIndexOf('/');
        if (slashIdx >= 0) {
            cleanName = cleanName.substring(slashIdx + 1);
        }
        int dotIdx = cleanName.lastIndexOf('.');
        if (dotIdx < 0 || dotIdx == cleanName.length() - 1) {
            return "";
        }
        return cleanName.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 解析纯文本：优先 UTF-8，若出现 Unicode 替换符 U+FFFD 则回退 GBK 解码，并去除 UTF-8 BOM。
     *
     * @param bytes 文件字节
     * @return 解码后的字符串
     */
    String parseTxt(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') >= 0) {
            text = new String(bytes, Charset.forName("GBK"));
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        return text;
    }

    /**
     * 使用 PDFBox 解析 PDF 全部页面文本。
     *
     * @param bytes PDF 文件字节
     * @return 提取文本
     */
    String parsePdf(byte[] bytes) {
        try (PDDocument doc = PDDocument.load(bytes)) {
            return new PDFTextStripper().getText(doc);
        } catch (Exception e) {
            log.warn("PDF 文件解析异常: {}", e.getMessage());
            throw new BusinessException(ErrorCode.BAD_REQUEST, "PDF 文件解析失败，请确认文件未损坏或加密码保护");
        }
    }

    /**
     * 使用 Apache POI 解析 docx 段落与表格文本。
     *
     * @param bytes docx 文件字节
     * @return 提取文本
     */
    String parseDocx(byte[] bytes) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            XWPFWordExtractor extractor = new XWPFWordExtractor(doc);
            return extractor.getText();
        } catch (Exception e) {
            log.warn("DOCX 文件解析异常: {}", e.getMessage());
            throw new BusinessException(ErrorCode.BAD_REQUEST, "Word 文档解析失败，请确认文件未损坏且为 .docx 格式");
        }
    }
}
