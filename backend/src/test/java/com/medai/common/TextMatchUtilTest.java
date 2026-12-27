package com.medai.common;

import com.medai.common.util.TextMatchUtil;
import com.medai.dto.analysis.AiAnalysisPayload;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 原文引用三级匹配工具单元测试（UT-05）。
 *
 * <p>纯 JUnit 5 测试，不依赖 Spring 容器与数据库，验证 EXACT / FUZZY / UNMATCHED 及批量回填的安全性。</p>
 */
class TextMatchUtilTest {

    /**
     * 1. EXACT 精确命中：起始下标精确落在原文子串位置。
     */
    @Test
    void testExactMatchReturnsAccurateOffsets() {
        String raw = "主诉：反复胸闷伴胸骨后疼痛3天。";
        String quote = "反复胸闷伴胸骨后疼痛3天";

        TextMatchUtil.MatchResult result = TextMatchUtil.match(raw, quote);

        assertEquals("EXACT", result.getMatchStatus());
        assertEquals(3, result.getStartOffset());
        assertEquals(3 + quote.length(), result.getEndOffset());
        assertEquals(quote, raw.substring(result.getStartOffset(), result.getEndOffset()));
    }

    /**
     * 2. FUZZY 容错命中：标点替换为空格、英文大小写与全角/空格差异均能通过归一化定位并还原原文区间。
     */
    @Test
    void testFuzzyMatchHandlesPunctuationAndCaseDifferences() {
        // 2a. 原文中文逗号，引用写成空格
        String raw = "主诉：反复胸闷，加重3天";
        String quote = "反复胸闷 加重3天";
        TextMatchUtil.MatchResult fuzzy = TextMatchUtil.match(raw, quote);

        assertEquals("FUZZY", fuzzy.getMatchStatus());
        assertTrue(fuzzy.getStartOffset() >= 0);
        assertTrue(fuzzy.getStartOffset() < fuzzy.getEndOffset());
        assertTrue(fuzzy.getEndOffset() <= raw.length());
        assertEquals(3, fuzzy.getStartOffset());
        assertEquals("反复胸闷，加重3天", raw.substring(fuzzy.getStartOffset(), fuzzy.getEndOffset()));

        // 2b. 原文含英文大小写与空格，引用去掉空格并全部小写
        String rawBp = "体格检查：BP 168/98mmHg，心率102次/分";
        TextMatchUtil.MatchResult fuzzyBp = TextMatchUtil.match(rawBp, "bp168/98mmhg");
        assertEquals("FUZZY", fuzzyBp.getMatchStatus());
        assertTrue(fuzzyBp.getStartOffset() >= 0);
        assertTrue(fuzzyBp.getEndOffset() <= rawBp.length());
        assertEquals("BP 168/98mmHg", rawBp.substring(fuzzyBp.getStartOffset(), fuzzyBp.getEndOffset()));
    }

    /**
     * 3. 幻觉/编造引用：原文完全未提及的内容必须返回 (-1, -1, UNMATCHED)，绝不乱高亮。
     */
    @Test
    void testHallucinatedQuoteIsUnmatched() {
        String raw = "主诉：反复胸闷3天。既往史：高血压10年。体格检查：BP 168/98mmHg。";
        TextMatchUtil.MatchResult result = TextMatchUtil.match(raw, "患者自述有十年的核磁共振异常史");

        assertEquals("UNMATCHED", result.getMatchStatus());
        assertEquals(-1, result.getStartOffset());
        assertEquals(-1, result.getEndOffset());
    }

    /**
     * 4. 边界拦截：null、空串、纯空白、单字（<2字）、空原文均安全返回 UNMATCHED 且不抛异常。
     */
    @Test
    void testBoundaryInputsAreSafelyRejected() {
        String raw = "主诉：胸痛3小时，伴心悸。";
        String[] invalidQuotes = {null, "", "   ", "痛", " 痛 "};
        for (String q : invalidQuotes) {
            TextMatchUtil.MatchResult r = TextMatchUtil.match(raw, q);
            assertEquals("UNMATCHED", r.getMatchStatus());
            assertEquals(-1, r.getStartOffset());
            assertEquals(-1, r.getEndOffset());
        }

        TextMatchUtil.MatchResult nullRaw = TextMatchUtil.match(null, "胸痛3小时");
        assertEquals("UNMATCHED", nullRaw.getMatchStatus());
        assertEquals(-1, nullRaw.getStartOffset());
        assertEquals(-1, nullRaw.getEndOffset());

        TextMatchUtil.MatchResult emptyRaw = TextMatchUtil.match("", "胸痛3小时");
        assertEquals("UNMATCHED", emptyRaw.getMatchStatus());
        assertEquals(-1, emptyRaw.getEndOffset());
    }

    /**
     * 5. fillEvidence 集成测试：覆盖 structured 全部子项、diagnoses、aiQcIssues 与 null 元素安全。
     */
    @Test
    void testFillEvidencePopulatesAllNestedFields() {
        String raw = "主诉：反复胸闷伴胸骨后疼痛3天。\n既往史：高血压 10年，2型糖尿病6年。\n"
                + "过敏史：青霉素过敏。\n体格检查：BP 168/98mmHg。\n初步计划：拟予阿司匹林口服抗血小板。";

        AiAnalysisPayload payload = new AiAnalysisPayload();
        AiAnalysisPayload.StructuredInfo structured = new AiAnalysisPayload.StructuredInfo();

        AiAnalysisPayload.EvidenceField cc = evidence("反复胸闷", "反复胸闷伴胸骨后疼痛3天");
        structured.setChiefComplaint(cc);

        List<AiAnalysisPayload.EvidenceField> symptoms = new ArrayList<>();
        symptoms.add(evidence("胸闷", "反复胸闷伴胸骨后疼痛"));
        symptoms.add(evidence("编造症状", "患者自述十年核磁共振异常史"));
        symptoms.add(null); // 验证列表中 null 元素不抛 NPE
        structured.setSymptoms(symptoms);

        List<AiAnalysisPayload.EvidenceField> pastList = new ArrayList<>();
        pastList.add(evidence("高血压病史10年", "高血压10年 2型糖尿病6年")); // 逗号被替换为空格 → FUZZY
        structured.setPastHistory(pastList);

        structured.setAllergyHistory(evidence("青霉素过敏", "青霉素过敏"));

        List<AiAnalysisPayload.AbnormalIndicator> indicators = new ArrayList<>();
        AiAnalysisPayload.AbnormalIndicator bp = new AiAnalysisPayload.AbnormalIndicator();
        bp.setName("血压");
        bp.setEvidenceQuote("BP 168/98mmHg");
        indicators.add(bp);
        AiAnalysisPayload.AbnormalIndicator fakeInd = new AiAnalysisPayload.AbnormalIndicator();
        fakeInd.setName("脑钠肽");
        fakeInd.setEvidenceQuote("BNP 4500 pg/mL");
        indicators.add(fakeInd);
        structured.setAbnormalIndicators(indicators);
        payload.setStructured(structured);

        List<AiAnalysisPayload.DiagnosisItem> diagnoses = new ArrayList<>();
        AiAnalysisPayload.DiagnosisItem diag1 = new AiAnalysisPayload.DiagnosisItem();
        diag1.setName("冠状动脉粥样硬化性心脏病");
        diag1.setEvidenceQuote("拟予阿司匹林口服抗血小板");
        diagnoses.add(diag1);
        AiAnalysisPayload.DiagnosisItem diag2 = new AiAnalysisPayload.DiagnosisItem();
        diag2.setName("肺动脉高压");
        diag2.setEvidenceQuote("心脏彩超示右心导管肺动脉压显著升高");
        diagnoses.add(diag2);
        payload.setDiagnoses(diagnoses);

        List<AiAnalysisPayload.AiQcItem> qcItems = new ArrayList<>();
        AiAnalysisPayload.AiQcItem qc1 = new AiAnalysisPayload.AiQcItem();
        qc1.setTitle("过敏史冲突提醒");
        qc1.setEvidenceQuote("青霉素过敏");
        qcItems.add(qc1);
        AiAnalysisPayload.AiQcItem qc2 = new AiAnalysisPayload.AiQcItem();
        qc2.setTitle("幻觉质控项");
        qc2.setEvidenceQuote("患者拒绝一切治疗并要求出院");
        qcItems.add(qc2);
        payload.setAiQcIssues(qcItems);

        assertDoesNotThrow(() -> TextMatchUtil.fillEvidence(raw, null));
        assertDoesNotThrow(() -> TextMatchUtil.fillEvidence(null, payload));
        assertDoesNotThrow(() -> TextMatchUtil.fillEvidence(raw, payload));

        assertEquals("EXACT", cc.getMatchStatus());
        assertEquals("反复胸闷伴胸骨后疼痛3天", raw.substring(cc.getStartOffset(), cc.getEndOffset()));

        assertEquals("EXACT", symptoms.get(0).getMatchStatus());
        assertEquals("UNMATCHED", symptoms.get(1).getMatchStatus());
        assertEquals(-1, symptoms.get(1).getStartOffset());
        assertEquals(-1, symptoms.get(1).getEndOffset());

        assertEquals("FUZZY", pastList.get(0).getMatchStatus());
        assertTrue(raw.substring(pastList.get(0).getStartOffset(), pastList.get(0).getEndOffset())
                .contains("高血压"));

        assertEquals("EXACT", structured.getAllergyHistory().getMatchStatus());
        assertEquals("EXACT", bp.getMatchStatus());
        assertEquals("BP 168/98mmHg", raw.substring(bp.getStartOffset(), bp.getEndOffset()));
        assertEquals("UNMATCHED", fakeInd.getMatchStatus());
        assertEquals(-1, fakeInd.getEndOffset());

        assertEquals("EXACT", diag1.getMatchStatus());
        assertEquals("拟予阿司匹林口服抗血小板", raw.substring(diag1.getStartOffset(), diag1.getEndOffset()));
        assertEquals("UNMATCHED", diag2.getMatchStatus());
        assertEquals(-1, diag2.getStartOffset());
        assertEquals(-1, diag2.getEndOffset());

        assertEquals("EXACT", qc1.getMatchStatus());
        assertEquals("UNMATCHED", qc2.getMatchStatus());
        assertEquals(-1, qc2.getStartOffset());
        assertEquals(-1, qc2.getEndOffset());
    }

    private AiAnalysisPayload.EvidenceField evidence(String value, String quote) {
        AiAnalysisPayload.EvidenceField field = new AiAnalysisPayload.EvidenceField();
        field.setValue(value);
        field.setEvidenceQuote(quote);
        return field;
    }
}
