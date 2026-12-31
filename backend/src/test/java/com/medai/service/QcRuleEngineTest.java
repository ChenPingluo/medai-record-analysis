package com.medai.service;

import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.QcIssue;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.QcIssueMapper;
import com.medai.service.impl.QcEvaluateServiceImpl;
import com.medai.service.impl.QcRuleEngine;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * UT-07：确定性病历质控规则引擎（QcRuleEngine）与评分/合并集成单元测试。
 *
 * <p>纯 JUnit 5 内存测试：QcRuleEngine 直接 new 出来调用，QcEvaluateServiceImpl 通过 Mockito mock Mapper 验证合并落库逻辑。</p>
 */
class QcRuleEngineTest {

    private final QcRuleEngine engine = new QcRuleEngine();

    /** 规则 1：QC_CONTENT_TOO_SHORT —— 去空白不足 40 字检出 HIGH，内容充足不误报。 */
    @Test
    void testContentTooShort() {
        AiAnalysisPayload payload = buildPayload("咳嗽", "LOW");
        List<QcIssue> issues = engine.evaluate(buildPatient("无明确过敏史"), "主诉：咳嗽。", payload);

        Optional<QcIssue> found = findByCode(issues, "QC_CONTENT_TOO_SHORT");
        assertTrue(found.isPresent(), "短文本病历应触发 QC_CONTENT_TOO_SHORT");
        assertEquals("HIGH", found.get().getSeverity());
        assertEquals("RULE", found.get().getIssueSource());
        assertEquals("OPEN", found.get().getHandleStatus());
        assertEquals(-1, found.get().getStartOffset());

        List<QcIssue> normalIssues = engine.evaluate(buildPatient("无明确过敏史"), longNormalBackground(), payload);
        assertFalse(findByCode(normalIssues, "QC_CONTENT_TOO_SHORT").isPresent(), "正常长度病历不应触发内容过短规则");
    }

    /** 规则 2：QC_MISSING_CHIEF_COMPLAINT —— 原文无主诉且结构化主诉为空时才触发（两条件缺一不可）。 */
    @Test
    void testMissingChiefComplaint() {
        String rawWithoutChief = "现病史：患者反复咳嗽咳痰3天，伴胸闷气促，活动后加重，无明显发热盗汗。\n"
                + "过敏史：无明确药物过敏史。\n体格检查：BP 120/80mmHg，心率80次/分。";

        // 场景 1：原文无“主诉”且结构化主诉为 null
        List<QcIssue> issues1 = engine.evaluate(buildPatient("无"), rawWithoutChief, buildPayload(null, "LOW"));
        assertTrue(findByCode(issues1, "QC_MISSING_CHIEF_COMPLAINT").isPresent());
        assertEquals("HIGH", findByCode(issues1, "QC_MISSING_CHIEF_COMPLAINT").get().getSeverity());

        // 场景 2：原文无“主诉”且结构化主诉为“未提及”
        List<QcIssue> issues2 = engine.evaluate(buildPatient("无"), rawWithoutChief, buildPayload("未提及", "LOW"));
        assertTrue(findByCode(issues2, "QC_MISSING_CHIEF_COMPLAINT").isPresent());

        // 场景 3：原文包含“主诉”关键词时，即使结构化主诉为空也不触发
        String rawWithChief = "主诉：咳嗽咳痰3天。\n" + rawWithoutChief;
        List<QcIssue> issues3 = engine.evaluate(buildPatient("无"), rawWithChief, buildPayload("未提及", "LOW"));
        assertFalse(findByCode(issues3, "QC_MISSING_CHIEF_COMPLAINT").isPresent());

        // 场景 4：原文无“主诉”关键词但结构化提取到了明确主诉值，不触发
        List<QcIssue> issues4 = engine.evaluate(buildPatient("无"), rawWithoutChief, buildPayload("反复咳嗽咳痰3天", "LOW"));
        assertFalse(findByCode(issues4, "QC_MISSING_CHIEF_COMPLAINT").isPresent());
    }

    /** 规则 3：QC_MISSING_ALLERGY_RECORD —— 原文完全不含“过敏”时检出 MEDIUM，明确写无过敏史时不触发。 */
    @Test
    void testMissingAllergyRecord() {
        String rawNoAllergy = "主诉：反复咳嗽咳痰3天，伴低热。\n现病史：患者3天前受凉后出现咳嗽咳痰，痰色白，量多。\n"
                + "查体：BP 118/76mmHg，心率78次/分，双肺呼吸音粗。";
        List<QcIssue> issues = engine.evaluate(buildPatient("无明确过敏史"), rawNoAllergy, buildPayload("咳嗽3天", "LOW"));
        Optional<QcIssue> found = findByCode(issues, "QC_MISSING_ALLERGY_RECORD");
        assertTrue(found.isPresent(), "原文不含“过敏”二字应触发 QC_MISSING_ALLERGY_RECORD");
        assertEquals("MEDIUM", found.get().getSeverity());

        String rawWithNoAllergyRecord = rawNoAllergy + "\n过敏史：无明确过敏史。";
        List<QcIssue> issues2 = engine.evaluate(buildPatient("无明确过敏史"), rawWithNoAllergyRecord, buildPayload("咳嗽3天", "LOW"));
        assertFalse(findByCode(issues2, "QC_MISSING_ALLERGY_RECORD").isPresent(), "已记录“无明确过敏史”不应触发");

        String rawDenyAllergy = rawNoAllergy + "\n过敏史：否认药物过敏。";
        List<QcIssue> issues3 = engine.evaluate(buildPatient("无明确过敏史"), rawDenyAllergy, buildPayload("咳嗽3天", "LOW"));
        assertFalse(findByCode(issues3, "QC_MISSING_ALLERGY_RECORD").isPresent());
    }

    /** 规则 4：QC_MISSING_VITAL_SIGNS —— 无任何生命体征标识时检出 MEDIUM，含 BP/T/体温 等任一标识不误报。 */
    @Test
    void testMissingVitalSigns() {
        String rawNoVital = "主诉：间断头晕不适2周。\n过敏史：无明确过敏史。\n"
                + "现病史：患者近2周自觉头晕乏力，晨起明显，休息后可缓解，饮食睡眠尚可，大小便正常，既往曾行PCI治疗。";
        List<QcIssue> issues = engine.evaluate(buildPatient("无"), rawNoVital, buildPayload("头晕2周", "LOW"));
        Optional<QcIssue> found = findByCode(issues, "QC_MISSING_VITAL_SIGNS");
        assertTrue(found.isPresent(), "缺少生命体征应检出规则编码严格为 QC_MISSING_VITAL_SIGNS 的 MEDIUM 项");
        assertEquals("MEDIUM", found.get().getSeverity());

        String[] vitalSamples = {
                "主诉：头晕。查体：BP 120/80mmHg，余正常。",
                "主诉：头晕。查体：T 36.5℃，余正常。",
                "主诉：头晕。查体：BP 168/98，心率82次/分。",
                "主诉：头晕。查体：体温36.6℃，精神可。"
        };
        for (String sample : vitalSamples) {
            List<QcIssue> result = engine.evaluate(buildPatient("无"), sample + "现病史：患者一般情况良好，无特殊不适主诉补充说明。",
                    buildPayload("头晕", "LOW"));
            assertFalse(findByCode(result, "QC_MISSING_VITAL_SIGNS").isPresent(),
                    "包含生命体征标识不应误报: " + sample);
        }
    }

    /** 规则 5（核心重点）：QC_ALLERGY_CONFLICT 检出 HIGH 且精准高亮“拟予阿司匹林”片段。 */
    @Test
    void testAllergyConflictHitAndExactOffsets() {
        PatientInfo patient = buildPatient("青霉素过敏、阿司匹林不耐受（曾致胃出血）");
        String raw = "主诉：反复胸闷伴胸骨后压榨样疼痛3天。\n"
                + "现病史：患者3天前快走后出现胸闷胸痛，向左肩背部放射，伴出汗。查体：BP 160/95mmHg。\n"
                + "过敏史：青霉素过敏\n"
                + "初步计划：拟予阿司匹林抗血小板并完善心电图检查。";

        List<QcIssue> issues = engine.evaluate(patient, raw, buildPayload("反复胸闷伴胸痛3天", "HIGH"));
        List<QcIssue> conflicts = issues.stream()
                .filter(q -> "QC_ALLERGY_CONFLICT".equals(q.getRuleCode()))
                .toList();
        assertEquals(1, conflicts.size(), "过敏冲突规则每条报告最多报一次，避免重复扣 25 分");

        QcIssue issue = conflicts.get(0);
        assertEquals("QC_ALLERGY_CONFLICT", issue.getRuleCode());
        assertEquals("HIGH", issue.getSeverity());
        assertEquals("RULE", issue.getIssueSource());
        assertEquals("疑似过敏/不耐受药物冲突预警", issue.getTitle());
        assertNotNull(issue.getEvidenceQuote(), "过敏冲突证据摘录不能为空");
        assertTrue(issue.getEvidenceQuote().contains("阿司匹林"), "证据摘录必须包含冲突药物阿司匹林");

        assertNotNull(issue.getStartOffset());
        assertNotNull(issue.getEndOffset());
        assertTrue(issue.getStartOffset() >= 0 && issue.getEndOffset() > issue.getStartOffset()
                        && issue.getEndOffset() <= raw.length(),
                "偏移区间必须合法有效");
        assertTrue(raw.substring(issue.getStartOffset(), issue.getEndOffset()).contains("阿司匹林"),
                "按 startOffset/endOffset 切回原文必须精确包含冲突药物");
        assertTrue(issue.getStartOffset() > raw.indexOf("过敏史"),
                "高亮区间应落在“初步计划/拟予”用药语境处，而非前文过敏史陈述处");
    }

    /** 规则 5（防误报重点）：青霉素过敏但仅出现过敏史、计划用头孢呋辛不误报；既往吃阿司匹林胃出血描述不误报。 */
    @Test
    void testAllergyConflictNoFalsePositive() {
        // 场景 A：患者仅青霉素过敏，过敏史段出现青霉素，但用药计划用的是头孢呋辛
        PatientInfo penicillinPatient = buildPatient("青霉素过敏");
        String rawA = "主诉：咳嗽咳黄痰4天，伴发热。\n现病史：患者4天前受凉后咳嗽咳痰。查体：BP 122/78mmHg。\n"
                + "过敏史：青霉素过敏\n"
                + "初步计划：拟予头孢呋辛抗感染治疗，完善血常规检查并建议复查。";
        List<QcIssue> issuesA = engine.evaluate(penicillinPatient, rawA, buildPayload("咳嗽咳黄痰4天", "MEDIUM"));
        assertFalse(findByCode(issuesA, "QC_ALLERGY_CONFLICT").isPresent(),
                "过敏药仅出现在过敏史段、用药计划为不过敏药物时严禁误报过敏冲突");

        // 场景 B：患者阿司匹林不耐受，既往史写“既往服用阿司匹林后曾发生消化道出血”，本次计划改用氯吡格雷
        PatientInfo aspirinPatient = buildPatient("青霉素过敏、阿司匹林不耐受");
        String rawB = "主诉：胸闷胸痛2天。\n查体：BP 146/88mmHg。\n"
                + "过敏史：青霉素过敏，既往服用阿司匹林后曾发生消化道出血。\n"
                + "初步计划：拟予氯吡格雷抗血小板并心电监护，完善心电图检查。";
        List<QcIssue> issuesB = engine.evaluate(aspirinPatient, rawB, buildPayload("胸闷胸痛2天", "HIGH"));
        assertFalse(findByCode(issuesB, "QC_ALLERGY_CONFLICT").isPresent(),
                "既往不良反应自述不能误判为本次开药冲突");

        // 场景 C（青霉素类交叉过敏联动）：青霉素过敏患者计划口服阿莫西林应预警
        String rawC = "主诉：咽痛3天。\n查体：BP 120/80mmHg。\n过敏史：青霉素过敏。\n初步计划：拟予阿莫西林口服抗感染并随访。";
        List<QcIssue> issuesC = engine.evaluate(penicillinPatient, rawC, buildPayload("咽痛3天", "LOW"));
        assertTrue(findByCode(issuesC, "QC_ALLERGY_CONFLICT").isPresent(), "青霉素过敏患者使用阿莫西林应联动预警");
    }

    /** 规则 6：QC_HIGH_RISK_NO_FOLLOWUP —— riskLevel=HIGH 且无处置随访词时触发 LOW，LOW 风险绝不触发。 */
    @Test
    void testHighRiskNoFollowUp() {
        // 背景包含主诉、过敏史、血压且长度充足，也不含 监护/转诊/告知/随访/急诊/复查
        String baseRaw = "主诉：反复胸闷伴心悸5天。\n现病史：患者5天前无明显诱因出现胸闷心悸，休息后可好转。\n"
                + "过敏史：无明确药物过敏史。\n查体：BP 135/85mmHg，双肺呼吸音清，心律齐。";

        List<QcIssue> highIssues = engine.evaluate(buildPatient("无"), baseRaw, buildPayload("胸闷心悸5天", "HIGH"));
        Optional<QcIssue> found = findByCode(highIssues, "QC_HIGH_RISK_NO_FOLLOWUP");
        assertTrue(found.isPresent(), "HIGH 风险且缺少随访处置交代应触发 QC_HIGH_RISK_NO_FOLLOWUP");
        assertEquals("LOW", found.get().getSeverity());

        List<QcIssue> lowIssues = engine.evaluate(buildPatient("无"), baseRaw, buildPayload("胸闷心悸5天", "LOW"));
        assertFalse(findByCode(lowIssues, "QC_HIGH_RISK_NO_FOLLOWUP").isPresent(), "LOW 风险绝不触发高危随访规则");

        String withFollowUpRaw = baseRaw + "\n处理意见：已向家属交代病情，建议心电监护并1周后门诊复查随访。";
        List<QcIssue> guardedIssues = engine.evaluate(buildPatient("无"), withFollowUpRaw, buildPayload("胸闷心悸5天", "HIGH"));
        assertFalse(findByCode(guardedIssues, "QC_HIGH_RISK_NO_FOLLOWUP").isPresent(), "已交代监护与随访时不触发");
    }

    /** 质控评分公式（docs/07 §4.2）：25 + 15 + 8 + 4 = 52 扣分 → 48 分；大量扣分最低 0 分；空列表满分 100。 */
    @Test
    void testCalculateScoreFormula() {
        List<QcIssue> issues = new ArrayList<>();
        issues.add(buildIssue("QC_ALLERGY_CONFLICT", "HIGH"));       // -25
        issues.add(buildIssue("QC_MISSING_CHIEF_COMPLAINT", "HIGH")); // -15
        issues.add(buildIssue("QC_MISSING_ALLERGY_RECORD", "MEDIUM"));// -8
        issues.add(buildIssue("QC_HIGH_RISK_NO_FOLLOWUP", "LOW"));    // -4
        assertEquals(48, QcEvaluateServiceImpl.calculateScore(issues));

        assertEquals(100, QcEvaluateServiceImpl.calculateScore(new ArrayList<>()));
        assertEquals(100, QcEvaluateServiceImpl.calculateScore(null));

        List<QcIssue> heavyIssues = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            heavyIssues.add(buildIssue("QC_MISSING_CHIEF_COMPLAINT", "HIGH"));
            heavyIssues.add(buildIssue("QC_MISSING_ALLERGY_RECORD", "MEDIUM"));
        }
        assertEquals(0, QcEvaluateServiceImpl.calculateScore(heavyIssues), "扣分超过 100 时最低兜底为 0 分");
    }

    /** 质控服务缺失或明细落库失败时，调用方必须收到失败，避免提交默认满分。 */
    @Test
    void missingOrFailedEvaluationCannotReturnFullScore() {
        QcEvaluateService fallback = new com.medai.service.impl.NoopQcEvaluateServiceImpl();
        assertThrows(IllegalStateException.class, () -> fallback.evaluateAndSave(null, null, null, null));
        QcIssueMapper mapper = mock(QcIssueMapper.class);
        org.mockito.Mockito.doThrow(new IllegalStateException()).when(mapper).delete(ArgumentMatchers.any());
        QcEvaluateServiceImpl service = new QcEvaluateServiceImpl(engine, mapper, mock(AnalysisReportMapper.class));
        AnalysisReport report = new AnalysisReport();
        report.setId(3001L);
        assertThrows(IllegalStateException.class, () -> service.evaluateAndSave(
                buildPatient("无"), new MedicalRecordVersion(), report, buildPayload("头痛", "LOW")));
    }

    /** 集成逻辑验证：QcEvaluateServiceImpl 合并规则项与 AI 项、过敏类去重、TextMatchUtil 定位与落库。 */
    @Test
    void testEvaluateAndSaveMergeDeduplicateAndPersist() {
        QcIssueMapper qcMapper = mock(QcIssueMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        QcEvaluateServiceImpl service = new QcEvaluateServiceImpl(engine, qcMapper, reportMapper);

        PatientInfo patient = buildPatient("青霉素过敏、阿司匹林不耐受");
        MedicalRecordVersion version = new MedicalRecordVersion();
        version.setId(2002L);
        version.setRecordId(1001L);
        String raw = "主诉：头痛3天。\n过敏史：青霉素过敏\n初步计划：拟予阿司匹林口服抗血小板。查体：BP 120/80mmHg，情况稳定，密切随访。";
        version.setRawContent(raw);

        AnalysisReport report = new AnalysisReport();
        report.setId(3001L);
        report.setRecordId(1001L);
        report.setVersionId(2002L);

        AiAnalysisPayload payload = buildPayload("头痛3天", "MEDIUM");
        List<AiAnalysisPayload.AiQcItem> aiItems = new ArrayList<>();
        // 重复过敏冲突 AI 项：应被去重跳过
        AiAnalysisPayload.AiQcItem dupAllergy = new AiAnalysisPayload.AiQcItem();
        dupAllergy.setRuleCode("AI_ALLERGY_DRUG");
        dupAllergy.setSeverity("HIGH");
        dupAllergy.setTitle("疑似阿司匹林过敏冲突");
        aiItems.add(dupAllergy);
        // 独立 AI 语义项：应保留并定位原文
        AiAnalysisPayload.AiQcItem aiGeneral = new AiAnalysisPayload.AiQcItem();
        aiGeneral.setRuleCode("AI_QC_GENERAL");
        aiGeneral.setSeverity("MEDIUM");
        aiGeneral.setTitle("头痛性质描述欠具体");
        aiGeneral.setDescription("建议补充头痛部位、性质及伴随症状");
        aiGeneral.setEvidenceQuote("头痛3天");
        aiItems.add(aiGeneral);
        payload.setAiQcIssues(aiItems);

        QcEvaluateService.QcEvaluateResult result = service.evaluateAndSave(patient, version, report, payload);

        // 规则过敏冲突 -25，独立 AI MEDIUM -8 → 67 分；重复 AI 过敏项被去重不计分
        assertEquals(2, result.issues().size());
        assertEquals(67, result.score());
        assertEquals(67, report.getQcSummaryScore());

        QcIssue aiIssue = findByCode(result.issues(), "AI_QC_GENERAL").orElseThrow();
        assertEquals("AI", aiIssue.getIssueSource());
        assertEquals(3001L, aiIssue.getReportId());
        assertEquals(1001L, aiIssue.getRecordId());
        assertEquals(2002L, aiIssue.getVersionId());
        assertTrue(aiIssue.getStartOffset() >= 0 && "头痛3天".equals(raw.substring(aiIssue.getStartOffset(), aiIssue.getEndOffset())));

        verify(qcMapper, times(1)).delete(ArgumentMatchers.any());
        verify(qcMapper, times(2)).insert(ArgumentMatchers.any(QcIssue.class));
        verify(reportMapper, times(1)).update(ArgumentMatchers.isNull(), ArgumentMatchers.any());
    }

    // ==================== 测试辅助构造方法 ====================

    private PatientInfo buildPatient(String allergyHistory) {
        PatientInfo patient = new PatientInfo();
        patient.setId(101L);
        patient.setName("测试患者");
        patient.setAllergyHistory(allergyHistory);
        return patient;
    }

    private AiAnalysisPayload buildPayload(String chiefComplaintValue, String riskLevel) {
        AiAnalysisPayload payload = new AiAnalysisPayload();
        payload.setRiskLevel(riskLevel);
        payload.setSummary("测试摘要");
        AiAnalysisPayload.StructuredInfo structured = new AiAnalysisPayload.StructuredInfo();
        AiAnalysisPayload.EvidenceField chief = new AiAnalysisPayload.EvidenceField();
        chief.setValue(chiefComplaintValue);
        structured.setChiefComplaint(chief);
        payload.setStructured(structured);
        return payload;
    }

    private QcIssue buildIssue(String ruleCode, String severity) {
        QcIssue issue = new QcIssue();
        issue.setRuleCode(ruleCode);
        issue.setSeverity(severity);
        return issue;
    }

    private String longNormalBackground() {
        return "主诉：反复胸闷伴胸痛3天。\n现病史：患者3天前活动后出现胸闷不适，休息可缓解，无发热。\n"
                + "过敏史：无明确过敏史。\n体格检查：体温36.5℃，BP 120/80mmHg，心率76次/分。";
    }

    private Optional<QcIssue> findByCode(List<QcIssue> issues, String ruleCode) {
        return issues.stream().filter(q -> ruleCode.equals(q.getRuleCode())).findFirst();
    }
}
