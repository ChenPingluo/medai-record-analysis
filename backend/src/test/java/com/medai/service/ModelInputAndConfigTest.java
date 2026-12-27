package com.medai.service;

import com.medai.config.DeepSeekProperties;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;
import com.medai.service.impl.AiModelConfigResolver;
import com.medai.service.impl.DeepSeekClientServiceImpl;
import com.medai.service.impl.ModelInputBuilder;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模型输入隐私边界（F05）与统一模型覆盖优先级（F07）单元测试。
 */
class ModelInputAndConfigTest {

    @Test
    void testSharedBuilderRemovesNameAndRedactsInlinePii() {
        PatientInfo patient = new PatientInfo();
        patient.setName("王测试");
        patient.setGender("MALE");
        patient.setAge(55);
        patient.setAllergyHistory("青霉素过敏，联系家属王测试");
        patient.setPastHistory("高血压5年");

        MedicalRecord record = new MedicalRecord();
        record.setDepartment("心内科");
        record.setVisitType("OUTPATIENT");
        record.setVisitDate(LocalDate.of(2026, 12, 20));
        record.setTitle("王测试复诊记录");

        MedicalRecordVersion version = new MedicalRecordVersion();
        version.setVersionNo(2);
        version.setRawContent("患者姓名：张三丰，手机13812345678，身份证321002198501011234，"
                + "邮箱demo@example.com，联系电话：0514-87654321。王测试主诉：胸闷2天。");

        ModelInputBuilder.BuiltInput analysisInput = ModelInputBuilder.buildAnalysisUserMessage(patient, record, version);
        ModelInputBuilder.BuiltInput chatInput = ModelInputBuilder.buildChatSystemMessage(patient, record, version);

        for (ModelInputBuilder.BuiltInput built : new ModelInputBuilder.BuiltInput[]{analysisInput, chatInput}) {
            assertFalse(built.text().contains("王测试"));
            assertFalse(built.text().contains("张三丰"));
            assertFalse(built.text().contains("13812345678"));
            assertFalse(built.text().contains("321002198501011234"));
            assertFalse(built.text().contains("demo@example.com"));
            assertFalse(built.text().contains("0514-87654321"));
            assertTrue(built.text().contains("匿名病例（已去姓名）"));
            assertTrue(built.text().contains("[姓名已脱敏]"));
            assertTrue(built.text().contains("[手机号已脱敏]"));
            assertTrue(built.text().contains("[身份证号已脱敏]"));
            assertTrue(built.text().contains("[邮箱已脱敏]"));
            assertTrue(built.text().contains("[电话已脱敏]"));
            assertTrue(built.text().contains("胸闷2天"));
            assertTrue(built.redactedCount() >= 6);
        }
    }

    @Test
    void testCleanClinicalTextUntouchedAndMockOmitsPatientName() {
        PatientInfo patient = new PatientInfo();
        patient.setName("王建国");
        patient.setGender("MALE");
        patient.setAge(62);
        patient.setAllergyHistory("无明确过敏史");

        String raw = "主诉：头痛3天。\n现病史：无明显诱因头痛，血压BP 120/80mmHg，体温T 36.5℃。\n过敏史：否认过敏史。";
        ModelInputBuilder.RedactionResult res = ModelInputBuilder.redactText(raw, patient.getName());
        assertEquals(raw, res.text());
        assertEquals(0, res.redactedCount());

        DeepSeekProperties props = new DeepSeekProperties();
        props.setMockEnabled(true);
        DeepSeekClientServiceImpl client = new DeepSeekClientServiceImpl(props);
        MedicalRecord record = new MedicalRecord();
        record.setDepartment("神经内科");
        MedicalRecordVersion version = new MedicalRecordVersion();
        version.setRawContent(raw);
        DeepSeekClientService.DeepSeekResult mock = client.analyze(patient, record, version, null);
        assertFalse(mock.payload().getSummary().contains("王建国"));
    }

    @Test
    void testModelConfigPrecedenceTemplateOverEnvOverDefault() {
        DeepSeekProperties props = new DeepSeekProperties();
        props.setModel("env-model-x");

        PromptTemplate tpl = new PromptTemplate();
        tpl.setId(9L);
        tpl.setName("自定义模板");
        tpl.setModelName("tpl-model-y");
        AiModelConfigResolver.EffectiveModel fromTpl = AiModelConfigResolver.resolveStatic(tpl, props);
        assertEquals("tpl-model-y", fromTpl.modelName());
        assertEquals("TEMPLATE", fromTpl.source());

        tpl.setModelName("   ");
        AiModelConfigResolver.EffectiveModel fromEnv = AiModelConfigResolver.resolveStatic(tpl, props);
        assertEquals("env-model-x", fromEnv.modelName());
        assertEquals("ENV", fromEnv.source());

        props.setModel(" ");
        AiModelConfigResolver.EffectiveModel fromDefault = AiModelConfigResolver.resolveStatic(null, props);
        assertEquals("deepseek-chat", fromDefault.modelName());
        assertEquals("DEFAULT", fromDefault.source());
    }
}
