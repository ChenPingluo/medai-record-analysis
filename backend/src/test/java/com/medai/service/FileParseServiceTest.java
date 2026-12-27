package com.medai.service;

import com.medai.common.exception.BusinessException;
import com.medai.dto.record.FileParseVO;
import com.medai.service.impl.FileParseServiceImpl;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 病历文件解析服务单元测试（UT-03）。
 *
 * <p>直接 new 实现类，使用 MockMultipartFile + POI/PDFBox 内存生成真实文件，不启动 Spring 上下文。</p>
 */
class FileParseServiceTest {

    private FileParseServiceImpl fileParseService;

    @BeforeEach
    void setUp() {
        fileParseService = new FileParseServiceImpl();
    }

    /**
     * UTF-8 编码 .txt 中文病历正确提取，字符数与文本长度一致。
     */
    @Test
    void parseUtf8TxtExtractsChineseContent() {
        String content = "主诉：反复胸闷3天。\n现病史：患者3天前活动后出现胸闷，休息可缓解。";
        MockMultipartFile file = new MockMultipartFile("file", "门诊病历.txt", "text/plain",
                content.getBytes(StandardCharsets.UTF_8));

        FileParseVO vo = fileParseService.parseFile(file);

        assertEquals("门诊病历.txt", vo.getFileName());
        assertEquals(content, vo.getExtractedText());
        assertEquals(Integer.valueOf(content.length()), vo.getCharCount());
    }

    /**
     * GBK 编码 .txt 中文病历自动回退解码，不出现乱码替换符。
     */
    @Test
    void parseGbkTxtFallsBackToGbkDecoding() {
        String content = "主诉：咳嗽咳痰3天。\n过敏史：青霉素过敏。";
        MockMultipartFile file = new MockMultipartFile("file", "住院病历.TXT", "text/plain",
                content.getBytes(Charset.forName("GBK")));

        FileParseVO vo = fileParseService.parseFile(file);

        assertEquals(content, vo.getExtractedText(), "GBK 编码中文应被正确兼容解码");
        assertEquals(Integer.valueOf(content.length()), vo.getCharCount());
    }

    /**
     * 使用 Apache POI 内存生成真实 .docx 文件并提取中文段落。
     */
    @Test
    void parseDocxExtractsChineseParagraphs() throws IOException {
        String line1 = "主诉：咳嗽咳痰伴发热3天";
        String line2 = "现病史：3天前受凉后出现咳嗽，咳黄黏痰，最高体温38.5℃。";
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p1 = doc.createParagraph();
            p1.createRun().setText(line1);
            XWPFParagraph p2 = doc.createParagraph();
            p2.createRun().setText(line2);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.write(baos);
            docxBytes = baos.toByteArray();
        }

        MockMultipartFile file = new MockMultipartFile("file", "门诊病历.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", docxBytes);

        FileParseVO vo = fileParseService.parseFile(file);

        assertEquals("门诊病历.docx", vo.getFileName());
        assertNotNull(vo.getExtractedText());
        assertTrue(vo.getExtractedText().contains(line1), "docx 提取文本应包含第一段中文");
        assertTrue(vo.getExtractedText().contains(line2), "docx 提取文本应包含第二段中文");
        assertEquals(Integer.valueOf(vo.getExtractedText().length()), vo.getCharCount());
    }

    /**
     * 使用 PDFBox 内存生成真实英文 PDF（Helvetica 不支持中文字形），验证 PDF 文本提取链路。
     */
    @Test
    void parsePdfExtractsTextContent() throws IOException {
        String pdfLine = "Chief Complaint: chest pain for 3 days, BP 168/98 mmHg";
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(50, 700);
                cs.showText(pdfLine);
                cs.endText();
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            pdfBytes = baos.toByteArray();
        }

        MockMultipartFile file = new MockMultipartFile("file", "门诊病历.pdf", "application/pdf", pdfBytes);

        FileParseVO vo = fileParseService.parseFile(file);

        assertEquals("门诊病历.pdf", vo.getFileName());
        assertNotNull(vo.getExtractedText());
        assertTrue(vo.getExtractedText().contains("chest pain"), "PDF 提取文本应包含 chest pain");
        assertTrue(vo.getExtractedText().contains("BP 168/98 mmHg"), "PDF 提取文本应包含血压指标");
        assertEquals(Integer.valueOf(vo.getExtractedText().length()), vo.getCharCount());
    }

    /**
     * 非法后缀 .exe 直接拦截并抛 BusinessException(400)。
     */
    @Test
    void rejectExeFileWithBadRequest() {
        MockMultipartFile exeFile = new MockMultipartFile("file", "virus.exe",
                "application/octet-stream", new byte[]{0x4D, 0x5A, 0x00, 0x01});

        BusinessException ex = assertThrows(BusinessException.class, () -> fileParseService.parseFile(exeFile));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains(".txt") && ex.getMessage().contains(".pdf") && ex.getMessage().contains(".docx"));
    }

    /**
     * 无扩展名或损坏 docx 内容也统一拦截为 400。
     */
    @Test
    void rejectInvalidExtensionOrCorruptedDocx() {
        MockMultipartFile noExtFile = new MockMultipartFile("file", "病历无后缀",
                "application/octet-stream", "主诉：胸痛".getBytes(StandardCharsets.UTF_8));
        BusinessException noExtEx = assertThrows(BusinessException.class, () -> fileParseService.parseFile(noExtFile));
        assertEquals(400, noExtEx.getCode());

        MockMultipartFile badDocx = new MockMultipartFile("file", "损坏.docx",
                "application/octet-stream", new byte[]{0x01, 0x02, 0x03, 0x04});
        BusinessException badDocxEx = assertThrows(BusinessException.class, () -> fileParseService.parseFile(badDocx));
        assertEquals(400, badDocxEx.getCode());
    }

    /**
     * 纯空白内容 .txt 抛出 400，提示手动粘贴或上传文字版文档。
     */
    @Test
    void rejectBlankTxtWithBadRequest() {
        MockMultipartFile blankTxt = new MockMultipartFile("file", "空白.txt", "text/plain",
                "   \r\n\t  \n  ".getBytes(StandardCharsets.UTF_8));

        BusinessException ex = assertThrows(BusinessException.class, () -> fileParseService.parseFile(blankTxt));
        assertEquals(400, ex.getCode());
        assertEquals("未提取到有效文字（可能是图片扫描版PDF），请手动粘贴文本或上传文字版文档", ex.getMessage());
    }

    /**
     * 空白页（无文字）PDF 视为扫描版图片，抛出 400 引导手动粘贴。
     */
    @Test
    void rejectBlankPdfWithoutTextWithBadRequest() throws IOException {
        byte[] blankPdfBytes;
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.save(baos);
            blankPdfBytes = baos.toByteArray();
        }
        MockMultipartFile blankPdf = new MockMultipartFile("file", "扫描件.pdf", "application/pdf", blankPdfBytes);

        BusinessException ex = assertThrows(BusinessException.class, () -> fileParseService.parseFile(blankPdf));
        assertEquals(400, ex.getCode());
        assertEquals("未提取到有效文字（可能是图片扫描版PDF），请手动粘贴文本或上传文字版文档", ex.getMessage());
    }

    /**
     * 空文件与超过 10MB 文件均被拒绝并返回 400。
     */
    @Test
    void rejectEmptyAndOversizedFiles() {
        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);
        BusinessException emptyEx = assertThrows(BusinessException.class, () -> fileParseService.parseFile(emptyFile));
        assertEquals(400, emptyEx.getCode());

        byte[] oversized = new byte[(int) (10L * 1024 * 1024 + 1)];
        MockMultipartFile bigFile = new MockMultipartFile("file", "big.txt", "text/plain", oversized);
        BusinessException bigEx = assertThrows(BusinessException.class, () -> fileParseService.parseFile(bigFile));
        assertEquals(400, bigEx.getCode());
        assertEquals("文件大小不能超过 10MB", bigEx.getMessage());
    }
}
