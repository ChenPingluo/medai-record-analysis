package com.medai.service;

import com.medai.common.exception.BusinessException;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.service.impl.DeepSeekClientServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DeepSeek 返回文本 JSON 清洗与反序列化单元测试（UT-06）。
 *
 * <p>纯 JUnit 5 测试，直接调用静态清洗方法，无 Spring 上下文与数据库依赖。</p>
 */
class DeepSeekJsonCleanerTest {

    /** 标准合法的内嵌 JSON 片段 */
    private static final String VALID_JSON_BODY = """
            {
              "riskLevel": "HIGH",
              "riskReason": "典型胸痛伴心电图ST段抬高",
              "summary": "62岁男性，反复胸闷伴胸骨后压榨样疼痛3天，心电图提示ST段抬高，建议立即心内科评估。",
              "structured": {
                "chiefComplaint": { "value": "反复胸闷伴胸痛3天", "evidenceQuote": "反复胸闷伴胸痛3天" },
                "symptoms": [ { "value": "胸闷", "evidenceQuote": "反复胸闷" } ],
                "pastHistory": [],
                "allergyHistory": { "value": "青霉素过敏", "evidenceQuote": "青霉素过敏" },
                "abnormalIndicators": [
                  { "name": "血压", "value": "168/98mmHg", "interpretation": "血压偏高", "evidenceQuote": "BP 168/98mmHg" }
                ]
              },
              "diagnoses": [
                { "name": "急性冠脉综合征", "confidence": "HIGH", "basis": "典型症状与心电图", "evidenceQuote": "ST段抬高" }
              ],
              "suggestions": {
                "furtherExams": ["18导联心电图"],
                "medicationNotes": ["注意过敏史"],
                "followUp": ["心内科随诊"]
              },
              "aiQcIssues": []
            }
            """;

    /**
     * 1. 带 ```json ... ``` Markdown 代码块包裹的合法 JSON → 清洗标记并正确反序列化嵌套字段。
     */
    @Test
    void testParseMarkdownCodeBlockWrappedJson() {
        String wrapped = "```json\n" + VALID_JSON_BODY + "\n```";
        AiAnalysisPayload payload = DeepSeekClientServiceImpl.cleanAndParse(wrapped);

        assertNotNull(payload);
        assertEquals("HIGH", payload.getRiskLevel());
        assertTrue(payload.getSummary().contains("反复胸闷"));
        assertNotNull(payload.getStructured());
        assertNotNull(payload.getStructured().getChiefComplaint());
        assertEquals("反复胸闷伴胸痛3天", payload.getStructured().getChiefComplaint().getValue());
        assertEquals(1, payload.getStructured().getSymptoms().size());
        assertEquals(1, payload.getStructured().getAbnormalIndicators().size());
        assertNotNull(payload.getDiagnoses());
        assertEquals(1, payload.getDiagnoses().size());
        assertEquals("急性冠脉综合征", payload.getDiagnoses().get(0).getName());
        assertEquals("HIGH", payload.getDiagnoses().get(0).getConfidence());
        assertNotNull(payload.getSuggestions());
        assertEquals(1, payload.getSuggestions().getFurtherExams().size());
    }

    /**
     * 2. 带开场白/结束语夹杂文本 → 首尾花括号截取后正确解析。
     */
    @Test
    void testParseTextWithPreambleAndEpilogue() {
        String noisy = "好的，以下是为您生成的病历分析结果：\n" + VALID_JSON_BODY + "\n希望以上分析对您有帮助，请医生审核。";
        AiAnalysisPayload payload = DeepSeekClientServiceImpl.cleanAndParse(noisy);

        assertEquals("HIGH", payload.getRiskLevel());
        assertEquals("青霉素过敏", payload.getStructured().getAllergyHistory().getValue());
        assertEquals("急性冠脉综合征", payload.getDiagnoses().get(0).getName());
    }

    /**
     * 3. 缺少 summary（空串、纯空白、null、字段不存在）→ 抛 BusinessException 且 code == 502。
     */
    @Test
    void testMissingSummaryThrows502() {
        String[] invalidBodies = {
                "{\"riskLevel\":\"LOW\",\"summary\":\"\"}",
                "{\"riskLevel\":\"LOW\",\"summary\":\"   \"}",
                "{\"riskLevel\":\"LOW\",\"summary\":null}",
                "{\"riskLevel\":\"LOW\"}"
        };
        for (String body : invalidBodies) {
            String wrapped = "```json\n" + body + "\n```";
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> DeepSeekClientServiceImpl.cleanAndParse(wrapped));
            assertEquals(502, ex.getCode());
        }
    }

    /**
     * 4. 缺失或非法 riskLevel → 抛 BusinessException(502) 禁止静默归为 MEDIUM；
     * 合法小写 riskLevel 自动转大写，未知多余字段被忽略不报错。
     */
    @Test
    void testInvalidRiskLevelThrows502AndValidLowerCaseNormalized() {
        String[] invalidBodies = {
                "{\"riskLevel\":\"UNKNOWN_RISK\",\"summary\":\"患者因头晕就诊，生命体征平稳。\"}",
                "{\"riskLevel\":\"\",\"summary\":\"患者因头晕就诊，生命体征平稳。\"}",
                "{\"riskLevel\":\"   \",\"summary\":\"患者因头晕就诊，生命体征平稳。\"}",
                "{\"riskLevel\":null,\"summary\":\"患者因头晕就诊，生命体征平稳。\"}",
                "{\"summary\":\"患者因头晕就诊，生命体征平稳。\"}"
        };
        for (String body : invalidBodies) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> DeepSeekClientServiceImpl.cleanAndParse(body));
            assertEquals(502, ex.getCode());
        }

        String lowerCase = "{\"riskLevel\":\"low\",\"summary\":\"普通感冒症状。\","
                + "\"extraField\":123,\"structured\":null}";
        AiAnalysisPayload payload = DeepSeekClientServiceImpl.cleanAndParse(lowerCase);
        assertEquals("LOW", payload.getRiskLevel());
        assertEquals("普通感冒症状。", payload.getSummary());
        assertNotNull(payload.getStructured());
        assertNotNull(payload.getStructured().getSymptoms());
        assertNotNull(payload.getDiagnoses());
        assertNotNull(payload.getSuggestions());
        assertNotNull(payload.getAiQcIssues());
    }

    /**
     * 5. 完全不是 JSON 的字符串或空响应 → 抛 BusinessException 且 code == 502。
     */
    @Test
    void testNonJsonOrEmptyTextThrows502() {
        String[] invalidInputs = {
                "DeepSeek error: upstream overloaded",
                "抱歉，我暂时无法完成该请求。",
                "",
                "   ",
                null
        };
        for (String input : invalidInputs) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> DeepSeekClientServiceImpl.cleanAndParse(input));
            assertEquals(502, ex.getCode());
        }
    }
}
