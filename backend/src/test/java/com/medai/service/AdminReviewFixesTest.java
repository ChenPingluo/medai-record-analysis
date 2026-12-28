package com.medai.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.medai.common.annotation.OperationLog;
import com.medai.common.aspect.OperationLogAspect;
import com.medai.common.context.LoginUser;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.common.util.LogErrorSanitizer;
import com.medai.config.DeepSeekProperties;
import com.medai.dto.admin.req.AssignPatientOwnerReq;
import com.medai.dto.admin.req.TransferUserDataReq;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.admin.vo.AdminDashboardVO;
import com.medai.dto.admin.vo.AssignPatientOwnerVO;
import com.medai.dto.admin.vo.PatientOwnershipSummaryVO;
import com.medai.dto.admin.vo.TransferUserDataVO;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.dto.log.OperationLogVO;
import com.medai.dto.patient.CreatePatientReq;
import com.medai.dto.patient.PatientVO;
import com.medai.dto.record.CreateRecordReq;
import com.medai.dto.record.CreateRecordVO;
import com.medai.dto.user.UpdateUserReq;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysOperationLog;
import com.medai.entity.SysUser;
import com.medai.mapper.AdminDashboardMapper;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.impl.AdminDashboardServiceImpl;
import com.medai.service.impl.AdminExportServiceImpl;
import com.medai.service.impl.AdminTransferServiceImpl;
import com.medai.service.impl.AiModelConfigResolver;
import com.medai.service.impl.MedicalRecordServiceImpl;
import com.medai.service.impl.OperationLogServiceImpl;
import com.medai.service.impl.PatientServiceImpl;
import com.medai.service.impl.UserServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 文档 17（F01～F06）与文档 18（R01 / R02）专项回归单元测试。
 */
class AdminReviewFixesTest {

    @BeforeAll
    static void initMybatisTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, MedicalRecord.class);
        TableInfoHelper.initTableInfo(assistant, MedicalRecordVersion.class);
        TableInfoHelper.initTableInfo(assistant, PatientInfo.class);
        TableInfoHelper.initTableInfo(assistant, SysOperationLog.class);
        TableInfoHelper.initTableInfo(assistant, SysUser.class);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        MDC.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    // ==================== F01：管理员代录病历归属与交接联动 ====================

    @Test
    void f01_adminProxyCreateRecordUsesPatientDoctorAsOwnerAndAdminAsVersionAuthor() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        SysOperationLogMapper logMapper = mock(SysOperationLogMapper.class);

        SysUser admin = buildUser(1L, "admin", "系统管理员", "信息科", "ADMIN", 1);
        SysUser doctorA = buildUser(2L, "dr_zhang", "张明远", "心血管内科", "DOCTOR", 1);
        SysUser doctorB = buildUser(3L, "dr_li", "李静雅", "心血管内科", "DOCTOR", 1);
        PatientInfo patientOfA = buildPatient(101L, 2L, 0);

        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        when(patientMapper.selectById(101L)).thenReturn(patientOfA);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 2L))).thenReturn(List.of(admin, doctorA));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(patientOfA);
        when(recordMapper.selectRawRecordNosByPrefix(any())).thenReturn(List.of());
        when(recordMapper.insert(any(MedicalRecord.class))).thenAnswer(inv -> {
            MedicalRecord r = inv.getArgument(0);
            r.setId(5001L);
            return 1;
        });
        when(versionMapper.insert(any(MedicalRecordVersion.class))).thenAnswer(inv -> {
            MedicalRecordVersion v = inv.getArgument(0);
            v.setId(6001L);
            return 1;
        });
        when(recordMapper.update(eq(null), any())).thenReturn(1);

        MedicalRecordServiceImpl recordService = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper, userMapper, reportMapper, null);
        CreateRecordReq req = new CreateRecordReq();
        req.setPatientId(101L);
        req.setDepartment("心血管内科");
        req.setVisitType("OUTPATIENT");
        req.setVisitDate(LocalDate.of(2026, 12, 27));
        req.setTitle("管理员代录胸闷病历");
        req.setRawContent("主诉：反复胸闷3天。既往史：高血压。过敏史：无明确过敏史。");

        CreateRecordVO created = recordService.createRecord(req);
        assertEquals(5001L, created.getRecordId());

        // 严格锁顺序：sys_user(升序) → patient_info
        InOrder order = inOrder(userMapper, patientMapper, recordMapper, versionMapper);
        order.verify(userMapper).selectListByIdsForUpdate(List.of(1L, 2L));
        order.verify(patientMapper).selectByIdForUpdate(101L);

        ArgumentCaptor<MedicalRecord> recCaptor = ArgumentCaptor.forClass(MedicalRecord.class);
        order.verify(recordMapper).insert(recCaptor.capture());
        MedicalRecord savedRecord = recCaptor.getValue();
        assertEquals(2L, savedRecord.getDoctorId(), "主管医生必须沿用患者归属医生 A");

        ArgumentCaptor<MedicalRecordVersion> verCaptor = ArgumentCaptor.forClass(MedicalRecordVersion.class);
        order.verify(versionMapper).insert(verCaptor.capture());
        assertEquals(1L, verCaptor.getValue().getCreatedBy(), "版本作者必须保留为实际操作人（管理员）");

        // 紧接着执行 A -> B 交接：不再触发 OWNERSHIP_CONFLICT，整批交接成功
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("POST", "/api/admin/users/2/transfer-data")));
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(doctorA, doctorB));
        when(patientMapper.selectActiveIdsByCreatorId(2L)).thenReturn(List.of(101L));
        when(recordMapper.selectActivePatientIdsByDoctorId(2L)).thenReturn(List.of(101L));
        when(patientMapper.selectRawByIdsForUpdate(List.of(101L))).thenReturn(List.of(patientOfA));
        when(patientMapper.selectActiveByCreatorIdForUpdate(2L)).thenReturn(List.of(patientOfA));
        when(recordMapper.selectActiveForTransferLock(2L, List.of(101L))).thenReturn(List.of(savedRecord));
        when(patientMapper.transferActiveOwner(List.of(101L), 2L, 3L)).thenReturn(1);
        when(recordMapper.transferActiveOwner(List.of(5001L), 2L, 3L)).thenReturn(1);
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        AdminTransferServiceImpl transferService =
                new AdminTransferServiceImpl(userMapper, patientMapper, recordMapper, logMapper);
        TransferUserDataReq transferReq = new TransferUserDataReq();
        transferReq.setTargetUserId(3L);
        transferReq.setReason("调岗");
        transferReq.setExpectedPatientCount(1);
        transferReq.setExpectedRecordCount(1);
        transferReq.setConfirmCrossDepartment(false);

        TransferUserDataVO transferVO = transferService.transferData(2L, transferReq);
        assertEquals(1, transferVO.getTransferredPatientCount());
        assertEquals(1, transferVO.getTransferredRecordCount());
    }

    @Test
    void f01_adminProxyCreateRecordRejectsDisabledOrAdminPatientOwner() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);

        SysUser admin = buildUser(1L, "admin", "系统管理员", "信息科", "ADMIN", 1);
        SysUser disabledDoc = buildUser(2L, "dr_zhang", "张明远", "心内科", "DOCTOR", 0);
        PatientInfo patientOfDisabled = buildPatient(102L, 2L, 0);

        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        when(patientMapper.selectById(102L)).thenReturn(patientOfDisabled);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 2L))).thenReturn(List.of(admin, disabledDoc));
        when(patientMapper.selectByIdForUpdate(102L)).thenReturn(patientOfDisabled);

        MedicalRecordServiceImpl recordService = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper, userMapper, reportMapper, null);
        CreateRecordReq req = new CreateRecordReq();
        req.setPatientId(102L);
        req.setDepartment("心内科");
        req.setVisitType("OUTPATIENT");
        req.setVisitDate(LocalDate.of(2026, 12, 27));
        req.setTitle("测试代录停用医生患者");
        req.setRawContent("主诉：咳嗽3天。");

        BusinessException ex = assertThrows(BusinessException.class, () -> recordService.createRecord(req));
        assertEquals(409, ex.getCode());
        verify(recordMapper, never()).insert(any(MedicalRecord.class));
    }

    // ==================== F02：日志写入脱敏与三出口共享输出过滤 ====================

    @OperationLog(module = "病历管理", action = "测试异常脱敏")
    @SuppressWarnings("unused")
    private void dummyLoggedAction() {
        // 供 OperationLogAspect 反射读取 @OperationLog 注解
    }

    @Test
    void f02_operationLogAspectNeverPersistsRawSensitiveUnknownErrorAndFiltersAllThreeExits() throws Throwable {
        String syntheticPhone = "13987654321";
        String syntheticIdCard = "32100119850615432X";
        String syntheticSnippet = "主诉：突发胸骨后压榨性疼痛3小时，血压168/98mmHg，拟口服阿司匹林";
        String syntheticFreeText = "昨夜因急性胆囊炎伴右上腹绞痛入院拟行腹腔镜胆囊切除术";

        // 1. 写入侧：OperationLogAspect 遇到未知 RuntimeException（含合成手机号、证件号、病历片段）仅保留类名与 requestId
        SysOperationLogMapper logMapper = mock(SysOperationLogMapper.class);
        OperationLogAspect aspect = new OperationLogAspect(logMapper);
        MDC.put("requestId", "req-f02-aspect");
        UserContext.set(new LoginUser(2L, "dr_zhang", "张医生", "心内科", "DOCTOR"));
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("POST", "/api/records")));

        ProceedingJoinPoint jp = mock(ProceedingJoinPoint.class);
        MethodSignature sig = mock(MethodSignature.class);
        Method dummyMethod = AdminReviewFixesTest.class.getDeclaredMethod("dummyLoggedAction");
        when(jp.getSignature()).thenReturn(sig);
        when(sig.getMethod()).thenReturn(dummyMethod);
        when(jp.getTarget()).thenReturn(this);
        when(jp.getArgs()).thenReturn(new Object[0]);
        when(jp.proceed()).thenThrow(new RuntimeException(
                "DB写入异常 phone=" + syntheticPhone + " idCard=" + syntheticIdCard + " " + syntheticSnippet));

        assertThrows(RuntimeException.class, () -> aspect.around(jp));

        ArgumentCaptor<SysOperationLog> savedLogCaptor = ArgumentCaptor.forClass(SysOperationLog.class);
        verify(logMapper).insert(savedLogCaptor.capture());
        String writtenMsg = savedLogCaptor.getValue().getErrorMsg();
        assertEquals("系统异常[RuntimeException] (requestId=req-f02-aspect)", writtenMsg);
        assertFalse(writtenMsg.contains(syntheticPhone));
        assertFalse(writtenMsg.contains(syntheticIdCard));
        assertFalse(writtenMsg.contains("阿司匹林"));

        // 2. 构造历史测试行（直接带有敏感原文与安全业务文案）
        SysOperationLog histPii = buildFailLog(1L, "req-hist-1",
                "异常: 手机号 " + syntheticPhone + " 身份证 " + syntheticIdCard);
        SysOperationLog histClinical = buildFailLog(2L, "req-hist-2", syntheticSnippet);
        SysOperationLog histFreeText = buildFailLog(3L, "req-hist-3", syntheticFreeText);
        SysOperationLog histSafeBusiness = buildFailLog(4L, "req-hist-4",
                "尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档");

        // 出口 A：日志分页查询（/api/logs）
        Page<SysOperationLog> mpPage = new Page<>(1, 10);
        mpPage.setRecords(List.of(histPii, histClinical, histFreeText, histSafeBusiness));
        mpPage.setTotal(4);
        when(logMapper.selectPage(any(), any())).thenReturn(mpPage);

        OperationLogServiceImpl logService = new OperationLogServiceImpl(logMapper);
        PageResult<OperationLogVO> logPage = logService.pageLogs(new OperationLogQueryReq());
        assertEquals(4, logPage.getList().size());
        assertRedactedWithoutRaw(logPage.getList().get(0).getErrorMsg(), "req-hist-1", syntheticPhone, syntheticIdCard, syntheticSnippet);
        assertRedactedWithoutRaw(logPage.getList().get(1).getErrorMsg(), "req-hist-2", syntheticPhone, syntheticIdCard, syntheticSnippet);
        assertRedactedWithoutRaw(logPage.getList().get(2).getErrorMsg(), "req-hist-3", syntheticPhone, syntheticIdCard, syntheticFreeText);
        assertEquals("尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档", logPage.getList().get(3).getErrorMsg());

        // 出口 B：管理总控台异常速览（/api/admin/dashboard）
        AdminDashboardMapper dashMapper = mock(AdminDashboardMapper.class);
        when(dashMapper.selectUserCounts()).thenReturn(new AdminDashboardMapper.UserCountRow());
        when(dashMapper.selectPatientCounts()).thenReturn(new AdminDashboardMapper.PatientCountRow());
        when(dashMapper.selectRecordCounts()).thenReturn(new AdminDashboardMapper.RecordCountRow());
        when(dashMapper.selectRecentAnalysisStats(any(), any())).thenReturn(new AdminDashboardMapper.RecentAnalysisStatsRow());
        when(dashMapper.selectChatStats(any(), any())).thenReturn(new AdminDashboardMapper.ChatStatsRow());
        when(dashMapper.selectRecentLogStats(any(), any())).thenReturn(new AdminDashboardMapper.LogStatsRow());
        when(dashMapper.selectDepartmentQcStats()).thenReturn(List.of());
        when(dashMapper.selectTopQcIssues()).thenReturn(List.of());
        when(dashMapper.selectDailyAnalysisTrend(any(), any())).thenReturn(List.of());
        when(dashMapper.selectDailyChatTrend(any(), any())).thenReturn(List.of());
        when(dashMapper.selectDailyFailLogTrend(any(), any())).thenReturn(List.of());
        when(dashMapper.selectAllDoctors()).thenReturn(List.of());

        AdminDashboardVO.RecentFailLogItem dashItem1 = new AdminDashboardVO.RecentFailLogItem();
        dashItem1.setId(1L);
        dashItem1.setRequestId("req-hist-1");
        dashItem1.setErrorMsg(histPii.getErrorMsg());
        AdminDashboardVO.RecentFailLogItem dashItem2 = new AdminDashboardVO.RecentFailLogItem();
        dashItem2.setId(2L);
        dashItem2.setRequestId("req-hist-2");
        dashItem2.setErrorMsg(histClinical.getErrorMsg());
        AdminDashboardVO.RecentFailLogItem dashItem3 = new AdminDashboardVO.RecentFailLogItem();
        dashItem3.setId(3L);
        dashItem3.setRequestId("req-hist-3");
        dashItem3.setErrorMsg(histFreeText.getErrorMsg());
        when(dashMapper.selectRecentFailLogs()).thenReturn(new ArrayList<>(List.of(dashItem1, dashItem2, dashItem3)));

        AiModelConfigResolver modelResolver = mock(AiModelConfigResolver.class);
        AdminDashboardServiceImpl dashService =
                new AdminDashboardServiceImpl(dashMapper, new DeepSeekProperties(), modelResolver);
        AdminDashboardVO dashboard = dashService.getDashboard();
        assertRedactedWithoutRaw(dashboard.getRecentFailLogs().get(0).getErrorMsg(), "req-hist-1", syntheticPhone, syntheticIdCard, syntheticSnippet);
        assertRedactedWithoutRaw(dashboard.getRecentFailLogs().get(1).getErrorMsg(), "req-hist-2", syntheticPhone, syntheticIdCard, syntheticSnippet);
        assertRedactedWithoutRaw(dashboard.getRecentFailLogs().get(2).getErrorMsg(), "req-hist-3", syntheticPhone, syntheticIdCard, syntheticFreeText);

        // 出口 C：Excel 日志导出（/api/admin/logs/export）POI 回读
        when(logMapper.selectList(any())).thenReturn(List.of(histPii, histClinical, histFreeText, histSafeBusiness));
        AdminExportServiceImpl exportService = new AdminExportServiceImpl(logService, logMapper, dashService);
        AdminExportService.ExportFile exported = exportService.exportOperationLogs(new OperationLogQueryReq());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(exported.content()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertRedactedWithoutRaw(sheet.getRow(1).getCell(10).getStringCellValue(), "req-hist-1", syntheticPhone, syntheticIdCard, syntheticSnippet);
            assertRedactedWithoutRaw(sheet.getRow(2).getCell(10).getStringCellValue(), "req-hist-2", syntheticPhone, syntheticIdCard, syntheticSnippet);
            assertRedactedWithoutRaw(sheet.getRow(3).getCell(10).getStringCellValue(), "req-hist-3", syntheticPhone, syntheticIdCard, syntheticFreeText);
            assertEquals("尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档", sheet.getRow(4).getCell(10).getStringCellValue());
        }
    }

    // ==================== R01：严格白名单日志脱敏（防前缀/短语混入自由文本绕过） ====================

    @Test
    void r01_sanitizerBlocksPrefixAndPhraseInjectedFreeTextAcrossAllThreeExits() throws Throwable {
        String freeText = "虚构患者小甲因咳嗽三天就诊";
        String prefixBypassAttempt = "参数校验失败，虚构患者小甲因咳嗽三天就诊";
        String phraseBypassAttempt = "虚构患者小甲已存在青霉素过敏记录";
        String phoneSample = "手机号13912345678";
        String exactAllowed = "尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档";
        String strictTemplateAllowed = "存在 2 份分析中病历，请等待分析结束后再交接";
        String templateBypassAttempt = "存在 2 份分析中病历，虚构患者小甲已存在";
        String httpTemplateAllowed = "DeepSeek 接口调用失败（HTTP 502），请检查 API Key 或额度";
        String httpTemplateBypass = "DeepSeek 接口调用失败（HTTP 502），请检查 API Key 或额度 额外信息";

        // 1. 直接函数级验证（涵盖文档 18 实测表与模板注入变体）
        assertRedactedWithoutRaw(LogErrorSanitizer.sanitizeForOutput(freeText, "req-r01-1"), "req-r01-1", freeText);
        assertRedactedWithoutRaw(LogErrorSanitizer.sanitizeForOutput(prefixBypassAttempt, "req-r01-2"), "req-r01-2", "小甲", "咳嗽");
        assertRedactedWithoutRaw(LogErrorSanitizer.sanitizeForOutput(phraseBypassAttempt, "req-r01-3"), "req-r01-3", "小甲", "青霉素");
        assertRedactedWithoutRaw(LogErrorSanitizer.sanitizeForOutput(phoneSample, "req-r01-4"), "req-r01-4", "13912345678");
        assertRedactedWithoutRaw(LogErrorSanitizer.sanitizeForOutput(templateBypassAttempt, "req-r01-5"), "req-r01-5", "小甲");
        assertRedactedWithoutRaw(LogErrorSanitizer.sanitizeForOutput(httpTemplateBypass, "req-r01-6"), "req-r01-6", "额外信息");
        assertEquals(exactAllowed, LogErrorSanitizer.sanitizeForOutput(exactAllowed, "req-r01-7"));
        assertEquals(strictTemplateAllowed, LogErrorSanitizer.sanitizeForOutput(strictTemplateAllowed, "req-r01-8"));
        assertEquals(httpTemplateAllowed, LogErrorSanitizer.sanitizeForOutput(httpTemplateAllowed, "req-r01-9"));
        // 非法 requestId 不得原样拼入占位符
        assertEquals("异常详情已脱敏 (requestId=-)", LogErrorSanitizer.sanitizeForOutput(freeText, "req 非法 小甲"));

        // 2. 写入侧：业务异常与非 200 Result 混入自由文本时按业务码生成固定摘要
        SysOperationLogMapper writeLogMapper = mock(SysOperationLogMapper.class);
        OperationLogAspect aspect = new OperationLogAspect(writeLogMapper);
        MDC.put("requestId", "req-r01-aspect");
        UserContext.set(new LoginUser(1L, "admin", "管理员", "信息科", "ADMIN"));
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("POST", "/api/patients")));

        Method dummyMethod = AdminReviewFixesTest.class.getDeclaredMethod("dummyLoggedAction");
        MethodSignature sig = mock(MethodSignature.class);
        when(sig.getMethod()).thenReturn(dummyMethod);

        ProceedingJoinPoint jpBe = mock(ProceedingJoinPoint.class);
        when(jpBe.getSignature()).thenReturn(sig);
        when(jpBe.getTarget()).thenReturn(this);
        when(jpBe.getArgs()).thenReturn(new Object[0]);
        when(jpBe.proceed()).thenThrow(new BusinessException(400, prefixBypassAttempt));
        assertThrows(BusinessException.class, () -> aspect.around(jpBe));

        ProceedingJoinPoint jpRes = mock(ProceedingJoinPoint.class);
        when(jpRes.getSignature()).thenReturn(sig);
        when(jpRes.getTarget()).thenReturn(this);
        when(jpRes.getArgs()).thenReturn(new Object[0]);
        when(jpRes.proceed()).thenReturn(Result.fail(409, phraseBypassAttempt));
        aspect.around(jpRes);

        ArgumentCaptor<SysOperationLog> writtenCaptor = ArgumentCaptor.forClass(SysOperationLog.class);
        verify(writeLogMapper, times(2)).insert(writtenCaptor.capture());
        assertEquals("业务异常[code=400] (requestId=req-r01-aspect)", writtenCaptor.getAllValues().get(0).getErrorMsg());
        assertEquals("业务异常[code=409] (requestId=req-r01-aspect)", writtenCaptor.getAllValues().get(1).getErrorMsg());

        // 3. 三大输出出口验证（日志列表 / 管理总控台 / Excel POI 回读）
        SysOperationLog rowPrefix = buildFailLog(11L, "req-r01-p", prefixBypassAttempt);
        SysOperationLog rowPhrase = buildFailLog(12L, "req-r01-h", phraseBypassAttempt);
        SysOperationLog rowExact = buildFailLog(13L, "req-r01-e", exactAllowed);
        SysOperationLog rowTemplate = buildFailLog(14L, "req-r01-t", strictTemplateAllowed);

        SysOperationLogMapper readLogMapper = mock(SysOperationLogMapper.class);
        Page<SysOperationLog> mpPage = new Page<>(1, 10);
        mpPage.setRecords(List.of(rowPrefix, rowPhrase, rowExact, rowTemplate));
        mpPage.setTotal(4);
        when(readLogMapper.selectPage(any(), any())).thenReturn(mpPage);
        when(readLogMapper.selectList(any())).thenReturn(List.of(rowPrefix, rowPhrase, rowExact, rowTemplate));

        OperationLogServiceImpl logService = new OperationLogServiceImpl(readLogMapper);
        PageResult<OperationLogVO> logPage = logService.pageLogs(new OperationLogQueryReq());
        assertRedactedWithoutRaw(logPage.getList().get(0).getErrorMsg(), "req-r01-p", "小甲", "咳嗽");
        assertRedactedWithoutRaw(logPage.getList().get(1).getErrorMsg(), "req-r01-h", "小甲", "青霉素");
        assertEquals(exactAllowed, logPage.getList().get(2).getErrorMsg());
        assertEquals(strictTemplateAllowed, logPage.getList().get(3).getErrorMsg());

        AdminDashboardMapper dashMapper = mock(AdminDashboardMapper.class);
        when(dashMapper.selectUserCounts()).thenReturn(new AdminDashboardMapper.UserCountRow());
        when(dashMapper.selectPatientCounts()).thenReturn(new AdminDashboardMapper.PatientCountRow());
        when(dashMapper.selectRecordCounts()).thenReturn(new AdminDashboardMapper.RecordCountRow());
        when(dashMapper.selectRecentAnalysisStats(any(), any())).thenReturn(new AdminDashboardMapper.RecentAnalysisStatsRow());
        when(dashMapper.selectChatStats(any(), any())).thenReturn(new AdminDashboardMapper.ChatStatsRow());
        when(dashMapper.selectRecentLogStats(any(), any())).thenReturn(new AdminDashboardMapper.LogStatsRow());
        when(dashMapper.selectDepartmentQcStats()).thenReturn(List.of());
        when(dashMapper.selectTopQcIssues()).thenReturn(List.of());
        when(dashMapper.selectDailyAnalysisTrend(any(), any())).thenReturn(List.of());
        when(dashMapper.selectDailyChatTrend(any(), any())).thenReturn(List.of());
        when(dashMapper.selectDailyFailLogTrend(any(), any())).thenReturn(List.of());
        when(dashMapper.selectAllDoctors()).thenReturn(List.of());

        AdminDashboardVO.RecentFailLogItem d1 = new AdminDashboardVO.RecentFailLogItem();
        d1.setId(11L);
        d1.setRequestId("req-r01-p");
        d1.setErrorMsg(prefixBypassAttempt);
        AdminDashboardVO.RecentFailLogItem d2 = new AdminDashboardVO.RecentFailLogItem();
        d2.setId(12L);
        d2.setRequestId("req-r01-h");
        d2.setErrorMsg(phraseBypassAttempt);
        AdminDashboardVO.RecentFailLogItem d3 = new AdminDashboardVO.RecentFailLogItem();
        d3.setId(14L);
        d3.setRequestId("req-r01-t");
        d3.setErrorMsg(strictTemplateAllowed);
        when(dashMapper.selectRecentFailLogs()).thenReturn(new ArrayList<>(List.of(d1, d2, d3)));

        AdminDashboardServiceImpl dashService =
                new AdminDashboardServiceImpl(dashMapper, new DeepSeekProperties(), mock(AiModelConfigResolver.class));
        AdminDashboardVO dash = dashService.getDashboard();
        assertRedactedWithoutRaw(dash.getRecentFailLogs().get(0).getErrorMsg(), "req-r01-p", "小甲", "咳嗽");
        assertRedactedWithoutRaw(dash.getRecentFailLogs().get(1).getErrorMsg(), "req-r01-h", "小甲", "青霉素");
        assertEquals(strictTemplateAllowed, dash.getRecentFailLogs().get(2).getErrorMsg());

        AdminExportServiceImpl exportService = new AdminExportServiceImpl(logService, readLogMapper, dashService);
        AdminExportService.ExportFile exported = exportService.exportOperationLogs(new OperationLogQueryReq());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(exported.content()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertRedactedWithoutRaw(sheet.getRow(1).getCell(10).getStringCellValue(), "req-r01-p", "小甲", "咳嗽");
            assertRedactedWithoutRaw(sheet.getRow(2).getCell(10).getStringCellValue(), "req-r01-h", "小甲", "青霉素");
            assertEquals(exactAllowed, sheet.getRow(3).getCell(10).getStringCellValue());
            assertEquals(strictTemplateAllowed, sheet.getRow(4).getCell(10).getStringCellValue());
        }
    }

    // ==================== R02：管理员建档指定启用医生 & 遗留管理员档案归属纠正 ====================

    @Test
    void r02_adminCreatePatientRequiresActiveDoctorAndAuditsOperator() {
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        SysOperationLogMapper logMapper = mock(SysOperationLogMapper.class);

        SysUser admin = buildUser(1L, "admin", "系统管理员", "信息科", "ADMIN", 1);
        SysUser doctorA = buildUser(2L, "dr_zhang", "张明远", "心内科", "DOCTOR", 1);
        SysUser disabledDoc = buildUser(3L, "dr_off", "停用医生", "心内科", "DOCTOR", 0);

        PatientServiceImpl patientService =
                new PatientServiceImpl(patientMapper, recordMapper, userMapper, null, logMapper);
        CreatePatientReq baseReq = new CreatePatientReq();
        baseReq.setName("代建患者甲");
        baseReq.setGender("MALE");
        baseReq.setAge(55);

        // 1. 管理员未指定 creatorId -> 400
        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        when(userMapper.selectByIdForUpdate(1L)).thenReturn(admin);
        BusinessException missingOwner = assertThrows(BusinessException.class, () -> patientService.createPatient(baseReq));
        assertEquals(400, missingOwner.getCode());
        verify(patientMapper, never()).insert(any(PatientInfo.class));

        // 2. 管理员指定停用医生 -> 409 OWNER_UNAVAILABLE
        baseReq.setCreatorId(3L);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 3L))).thenReturn(List.of(admin, disabledDoc));
        BusinessException disabledOwner = assertThrows(BusinessException.class, () -> patientService.createPatient(baseReq));
        assertEquals(409, disabledOwner.getCode());
        assertEquals("OWNER_UNAVAILABLE", ((AdminConflictVO) disabledOwner.getData()).getConflictType());

        // 3. 医生试图为他人建档 -> 403
        UserContext.set(new LoginUser(2L, "dr_zhang", "张明远", "心内科", "DOCTOR"));
        baseReq.setCreatorId(3L);
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(doctorA, disabledDoc));
        BusinessException crossDoc = assertThrows(BusinessException.class, () -> patientService.createPatient(baseReq));
        assertEquals(403, crossDoc.getCode());

        // 4. 管理员指定启用医生 -> 按升序加锁，落库 creator_id=2，并同事务记录代建审计日志
        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        MockHttpServletRequest httpReq = new MockHttpServletRequest("POST", "/api/patients");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpReq));
        baseReq.setCreatorId(2L);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 2L))).thenReturn(List.of(admin, doctorA));
        when(patientMapper.selectRawPatientNosByPrefix(any())).thenReturn(List.of());
        when(patientMapper.insert(any(PatientInfo.class))).thenAnswer(inv -> {
            PatientInfo p = inv.getArgument(0);
            p.setId(301L);
            return 1;
        });
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        PatientVO created = patientService.createPatient(baseReq);
        assertEquals(2L, created.getCreatorId());
        assertEquals("张明远", created.getCreatorName());
        assertEquals("DOCTOR", created.getCreatorRole());
        assertEquals(1, created.getCreatorStatus());
        assertEquals(Boolean.TRUE, httpReq.getAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR));

        ArgumentCaptor<SysOperationLog> auditCaptor = ArgumentCaptor.forClass(SysOperationLog.class);
        verify(logMapper).insert(auditCaptor.capture());
        assertEquals("代建患者 P=301 归属=2", auditCaptor.getValue().getAction());
    }

    @Test
    void r02_assignPatientOwnerCorrectsLegacyAdminArchiveAndBlocksUnsafeCases() {
        SysUserMapper userMapper = mock(SysUserMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        SysOperationLogMapper logMapper = mock(SysOperationLogMapper.class);

        SysUser admin = buildUser(1L, "admin", "系统管理员", "信息科", "ADMIN", 1);
        SysUser doctorA = buildUser(2L, "dr_zhang", "张明远", "心内科", "DOCTOR", 1);
        SysUser disabledDoc = buildUser(3L, "dr_off", "停用医生", "心内科", "DOCTOR", 0);

        PatientInfo adminPatient = buildPatient(201L, 1L, 0);
        adminPatient.setPatientNo("PT202612270201");
        adminPatient.setName("历史管理员名下患者");

        MedicalRecord adminOwnedRecord = new MedicalRecord();
        adminOwnedRecord.setId(701L);
        adminOwnedRecord.setPatientId(201L);
        adminOwnedRecord.setDoctorId(1L);
        adminOwnedRecord.setStatus("DRAFT");
        adminOwnedRecord.setDeleted(0);

        AdminTransferServiceImpl service =
                new AdminTransferServiceImpl(userMapper, patientMapper, recordMapper, logMapper);

        // 1. 概览统计校验
        when(patientMapper.selectRawById(201L)).thenReturn(adminPatient);
        when(userMapper.selectById(1L)).thenReturn(admin);
        when(recordMapper.countActiveByPatientId(201L)).thenReturn(1L);
        when(recordMapper.countActiveByPatientIdAndDoctorId(201L, 1L)).thenReturn(1L);
        when(recordMapper.countActiveByPatientIdAndOtherDoctor(201L, 1L)).thenReturn(0L);
        when(recordMapper.countAnalyzingByPatientId(201L)).thenReturn(0L);
        when(recordMapper.countDeletedByPatientId(201L)).thenReturn(2L);

        PatientOwnershipSummaryVO summary = service.getPatientOwnershipSummary(201L);
        assertEquals("ADMIN", summary.getCurrentOwnerRole());
        assertEquals(1L, summary.getSameOwnerActiveRecordCount());
        assertEquals(2L, summary.getDeletedRecordCount());

        // 2. 拦截：医生名下患者不可走纠正入口（应走医生数据交接）
        PatientInfo docPatient = buildPatient(202L, 2L, 0);
        when(patientMapper.selectRawById(202L)).thenReturn(docPatient);
        when(patientMapper.selectRawByIdForUpdate(202L)).thenReturn(docPatient);
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(doctorA, disabledDoc));
        AssignPatientOwnerReq docReq = buildAssignReq(3L, 2L, 0L, "历史归属纠正");
        BusinessException docBlocked = assertThrows(BusinessException.class,
                () -> service.assignPatientOwner(202L, docReq));
        assertEquals(409, docBlocked.getCode());
        assertEquals("OWNER_IS_DOCTOR", ((AdminConflictVO) docBlocked.getData()).getConflictType());

        // 3. 拦截：目标医生停用 -> OWNER_UNAVAILABLE
        when(patientMapper.selectRawByIdForUpdate(201L)).thenReturn(adminPatient);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 3L))).thenReturn(List.of(admin, disabledDoc));
        AssignPatientOwnerReq disabledReq = buildAssignReq(3L, 1L, 1L, "历史归属纠正");
        BusinessException disabledBlocked = assertThrows(BusinessException.class,
                () -> service.assignPatientOwner(201L, disabledReq));
        assertEquals(409, disabledBlocked.getCode());
        assertEquals("OWNER_UNAVAILABLE", ((AdminConflictVO) disabledBlocked.getData()).getConflictType());

        // 4. 拦截：存在第三方医生负责的在用病历 -> OWNERSHIP_CONFLICT
        MedicalRecord thirdPartyRecord = new MedicalRecord();
        thirdPartyRecord.setId(702L);
        thirdPartyRecord.setPatientId(201L);
        thirdPartyRecord.setDoctorId(9L);
        thirdPartyRecord.setStatus("DRAFT");
        thirdPartyRecord.setDeleted(0);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 2L))).thenReturn(List.of(admin, doctorA));
        when(recordMapper.selectActiveByPatientIdForUpdate(201L)).thenReturn(List.of(adminOwnedRecord, thirdPartyRecord));
        AssignPatientOwnerReq conflictReq = buildAssignReq(2L, 1L, 1L, "历史归属纠正");
        BusinessException thirdPartyBlocked = assertThrows(BusinessException.class,
                () -> service.assignPatientOwner(201L, conflictReq));
        assertEquals(409, thirdPartyBlocked.getCode());
        assertEquals("OWNERSHIP_CONFLICT", ((AdminConflictVO) thirdPartyBlocked.getData()).getConflictType());

        // 5. 拦截：存在分析中病历 -> ANALYZING
        adminOwnedRecord.setStatus("ANALYZING");
        when(recordMapper.selectActiveByPatientIdForUpdate(201L)).thenReturn(List.of(adminOwnedRecord));
        BusinessException analyzingBlocked = assertThrows(BusinessException.class,
                () -> service.assignPatientOwner(201L, conflictReq));
        assertEquals(409, analyzingBlocked.getCode());
        assertEquals("ANALYZING", ((AdminConflictVO) analyzingBlocked.getData()).getConflictType());

        // 6. 拦截：旧预览病历数不一致 -> STALE_PREVIEW
        adminOwnedRecord.setStatus("DRAFT");
        AssignPatientOwnerReq staleReq = buildAssignReq(2L, 1L, 0L, "历史归属纠正");
        BusinessException staleBlocked = assertThrows(BusinessException.class,
                () -> service.assignPatientOwner(201L, staleReq));
        assertEquals(409, staleBlocked.getCode());
        assertEquals("STALE_PREVIEW", ((AdminConflictVO) staleBlocked.getData()).getConflictType());

        // 7. 正常纠正：严格锁序 sys_user(升序) -> patient_info -> medical_record(升序)，同步更新患者与同归属病历并写审计摘要
        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/admin/patients/201/assign-owner");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        when(patientMapper.transferActiveOwner(List.of(201L), 1L, 2L)).thenReturn(1);
        when(recordMapper.transferActiveOwner(List.of(701L), 1L, 2L)).thenReturn(1);
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        AssignPatientOwnerVO result = service.assignPatientOwner(201L, conflictReq);
        assertEquals(201L, result.getPatientId());
        assertEquals(1L, result.getOldOwnerId());
        assertEquals(2L, result.getTargetDoctorId());
        assertEquals(1, result.getReassignedRecordCount());
        assertEquals(Boolean.TRUE, req.getAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR));

        InOrder order = inOrder(userMapper, patientMapper, recordMapper, logMapper);
        order.verify(userMapper).selectListByIdsForUpdate(List.of(1L, 2L));
        order.verify(patientMapper).selectRawByIdForUpdate(201L);
        order.verify(recordMapper).selectActiveByPatientIdForUpdate(201L);
        order.verify(patientMapper).transferActiveOwner(List.of(201L), 1L, 2L);
        order.verify(recordMapper).transferActiveOwner(List.of(701L), 1L, 2L);
        ArgumentCaptor<SysOperationLog> auditCaptor = ArgumentCaptor.forClass(SysOperationLog.class);
        order.verify(logMapper).insert(auditCaptor.capture());
        assertEquals("纠正归属 P=201 旧=1 新=2 R=1 C=历史归属纠正", auditCaptor.getValue().getAction());
    }

    private AssignPatientOwnerReq buildAssignReq(Long targetDoctorId, Long expectedOwnerId,
                                                 long expectedActiveRecordCount, String reason) {
        AssignPatientOwnerReq req = new AssignPatientOwnerReq();
        req.setTargetDoctorId(targetDoctorId);
        req.setExpectedCurrentOwnerId(expectedOwnerId);
        req.setExpectedActiveRecordCount(expectedActiveRecordCount);
        req.setReason(reason);
        return req;
    }

    // ==================== F03：并发建档/建病历编号唯一键冲突新事务重试 ====================

    @Test
    void f03_createPatientRetriesInFreshRequiresNewTransactionOnUniquePatientNoOnly() {
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);

        List<Integer> propagations = new ArrayList<>();
        when(txManager.getTransaction(any())).thenAnswer(inv -> {
            TransactionDefinition def = inv.getArgument(0);
            propagations.add(def.getPropagationBehavior());
            return new SimpleTransactionStatus();
        });

        UserContext.set(new LoginUser(2L, "dr_zhang", "张医生", "心内科", "DOCTOR"));
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "dr_zhang", "张医生", "心内科", "DOCTOR", 1));

        String prefix = "PT" + LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        AtomicInteger readAttempt = new AtomicInteger(0);
        when(patientMapper.selectRawPatientNosByPrefix(prefix)).thenAnswer(inv -> {
            if (readAttempt.getAndIncrement() == 0) {
                return List.of(prefix + "0001");
            }
            // 新事务快照读到了并发事务已提交的 0002
            return List.of(prefix + "0001", prefix + "0002");
        });

        AtomicInteger insertAttempt = new AtomicInteger(0);
        when(patientMapper.insert(any(PatientInfo.class))).thenAnswer(inv -> {
            PatientInfo p = inv.getArgument(0);
            if (insertAttempt.getAndIncrement() == 0) {
                throw new DuplicateKeyException(
                        "Duplicate entry '" + p.getPatientNo() + "' for key 'patient_info.uk_patient_no'");
            }
            p.setId(88L);
            return 1;
        });

        PatientServiceImpl patientService = new PatientServiceImpl(patientMapper, recordMapper, userMapper, txManager);
        CreatePatientReq req = new CreatePatientReq();
        req.setName("并发建档测试患者");
        req.setGender("MALE");
        req.setAge(50);

        PatientVO vo = patientService.createPatient(req);
        assertEquals(prefix + "0003", vo.getPatientNo());
        assertEquals(List.of(TransactionDefinition.PROPAGATION_REQUIRES_NEW, TransactionDefinition.PROPAGATION_REQUIRES_NEW),
                propagations);
        verify(txManager, times(1)).rollback(any(TransactionStatus.class));
        verify(txManager, times(1)).commit(any(TransactionStatus.class));

        // 非编号唯一索引异常（如外键约束）不得重试，直接上抛
        PatientInfoMapper fkPatientMapper = mock(PatientInfoMapper.class);
        when(fkPatientMapper.selectRawPatientNosByPrefix(prefix)).thenReturn(List.of());
        when(fkPatientMapper.insert(any(PatientInfo.class)))
                .thenThrow(new DataIntegrityViolationException("Cannot add or update a child row: fk_patient_creator"));
        PatientServiceImpl fkService = new PatientServiceImpl(fkPatientMapper, recordMapper, userMapper, txManager);
        assertThrows(DataIntegrityViolationException.class, () -> fkService.createPatient(req));
        verify(fkPatientMapper, times(1)).insert(any(PatientInfo.class));
    }

    @Test
    void f03_createRecordRetriesInFreshRequiresNewTransactionOnUniqueRecordNo() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);

        List<Integer> propagations = new ArrayList<>();
        when(txManager.getTransaction(any())).thenAnswer(inv -> {
            TransactionDefinition def = inv.getArgument(0);
            propagations.add(def.getPropagationBehavior());
            return new SimpleTransactionStatus();
        });

        UserContext.set(new LoginUser(2L, "dr_zhang", "张医生", "心内科", "DOCTOR"));
        PatientInfo patient = buildPatient(101L, 2L, 0);
        when(patientMapper.selectById(101L)).thenReturn(patient);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "dr_zhang", "张医生", "心内科", "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(patient);

        String prefix = "MR" + LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        AtomicInteger readAttempt = new AtomicInteger(0);
        when(recordMapper.selectRawRecordNosByPrefix(prefix)).thenAnswer(inv -> {
            if (readAttempt.getAndIncrement() == 0) {
                return List.of(prefix + "0001");
            }
            return List.of(prefix + "0001", prefix + "0002");
        });

        AtomicInteger insertAttempt = new AtomicInteger(0);
        when(recordMapper.insert(any(MedicalRecord.class))).thenAnswer(inv -> {
            MedicalRecord r = inv.getArgument(0);
            if (insertAttempt.getAndIncrement() == 0) {
                throw new DuplicateKeyException(
                        "Duplicate entry '" + r.getRecordNo() + "' for key 'medical_record.uk_record_no'");
            }
            r.setId(9001L);
            return 1;
        });
        when(versionMapper.insert(any(MedicalRecordVersion.class))).thenAnswer(inv -> {
            MedicalRecordVersion v = inv.getArgument(0);
            v.setId(9501L);
            return 1;
        });
        when(recordMapper.update(eq(null), any())).thenReturn(1);

        MedicalRecordServiceImpl recordService = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper, userMapper, reportMapper, txManager);
        CreateRecordReq req = new CreateRecordReq();
        req.setPatientId(101L);
        req.setDepartment("心内科");
        req.setVisitType("OUTPATIENT");
        req.setVisitDate(LocalDate.of(2026, 12, 27));
        req.setTitle("并发新建病历测试");
        req.setRawContent("主诉：胸闷3天。");

        CreateRecordVO vo = recordService.createRecord(req);
        assertEquals(prefix + "0003", vo.getRecordNo());
        assertEquals(List.of(TransactionDefinition.PROPAGATION_REQUIRES_NEW, TransactionDefinition.PROPAGATION_REQUIRES_NEW),
                propagations);
        verify(versionMapper, times(1)).insert(any(MedicalRecordVersion.class));
        verify(txManager, times(1)).rollback(any(TransactionStatus.class));
        verify(txManager, times(1)).commit(any(TransactionStatus.class));
    }

    // ==================== F04：医生变更为管理员前加锁校验在用归属 ====================

    @Test
    void f04_updateUserDoctorToAdminBlockedWhenActiveDataExistsAndAllowedWhenEmpty() {
        SysUserMapper userMapper = mock(SysUserMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);

        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        SysUser doctorA = buildUser(2L, "dr_zhang", "张明远", "心内科", "DOCTOR", 1);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(doctorA);
        when(patientMapper.countActiveByCreatorId(2L)).thenReturn(1L);
        when(recordMapper.countActiveByDoctorId(2L)).thenReturn(2L);

        UserServiceImpl userService = new UserServiceImpl(userMapper, patientMapper, recordMapper);
        UpdateUserReq promoteReq = new UpdateUserReq();
        promoteReq.setRealName("张明远");
        promoteReq.setRole("ADMIN");

        // 有在用数据时拦截并返回 HAS_ACTIVE_DATA
        BusinessException blocked = assertThrows(BusinessException.class,
                () -> userService.updateUser(2L, promoteReq));
        assertEquals(409, blocked.getCode());
        AdminConflictVO conflictVO = (AdminConflictVO) blocked.getData();
        assertNotNull(conflictVO);
        assertEquals("HAS_ACTIVE_DATA", conflictVO.getConflictType());
        assertEquals(3L, conflictVO.getConflictCount());
        verify(userMapper, never()).updateById(any(SysUser.class));

        // 仅剩已删数据（在用为 0）时允许升为管理员
        when(patientMapper.countActiveByCreatorId(2L)).thenReturn(0L);
        when(recordMapper.countActiveByDoctorId(2L)).thenReturn(0L);
        SysUser promoted = buildUser(2L, "dr_zhang", "张明远", "心内科", "ADMIN", 1);
        when(userMapper.selectById(2L)).thenReturn(promoted);

        var updated = userService.updateUser(2L, promoteReq);
        assertEquals("ADMIN", updated.getRole());
        verify(userMapper, times(1)).updateById(any(SysUser.class));
    }

    // ==================== F06：总控台只读可重复读事务与导出无事务生成工作簿 ====================

    @Test
    void f06_dashboardUsesReadOnlyRepeatableReadAndExportBuildsWorkbookOutsideTransaction() throws NoSuchMethodException {
        Method getDashboard = AdminDashboardServiceImpl.class.getMethod("getDashboard");
        Transactional tx = getDashboard.getAnnotation(Transactional.class);
        assertNotNull(tx, "getDashboard 必须声明 @Transactional");
        assertTrue(tx.readOnly(), "getDashboard 必须为只读事务");
        assertEquals(Isolation.REPEATABLE_READ, tx.isolation(), "getDashboard 必须使用 REPEATABLE_READ 隔离级别");

        Method exportQcSummary = AdminExportServiceImpl.class.getMethod("exportQcSummary");
        assertNull(exportQcSummary.getAnnotation(Transactional.class),
                "exportQcSummary 必须在事务外生成 Excel 工作簿，仅内部调用 getDashboard 持有一致性读事务");
    }

    private void assertRedactedWithoutRaw(String actual, String requestId, String... forbiddenRawTokens) {
        assertNotNull(actual);
        assertTrue(actual.contains("脱敏") && actual.contains(requestId), "期望已脱敏占位摘要: " + actual);
        for (String token : forbiddenRawTokens) {
            assertFalse(actual.contains(token), "输出不得包含原始敏感内容: " + token + " -> " + actual);
        }
        assertEquals(actual, LogErrorSanitizer.sanitizeForOutput(actual, requestId), "脱敏输出应具备幂等性");
    }

    private SysOperationLog buildFailLog(Long id, String requestId, String errorMsg) {
        SysOperationLog entity = new SysOperationLog();
        entity.setId(id);
        entity.setRequestId(requestId);
        entity.setUsername("dr_zhang");
        entity.setModule("病历管理");
        entity.setAction("新建病历");
        entity.setHttpMethod("POST");
        entity.setRequestUri("/api/records");
        entity.setRequestIp("127.0.0.1");
        entity.setStatus("FAIL");
        entity.setCostMs(12);
        entity.setErrorMsg(errorMsg);
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 27, 15, 0, 0));
        return entity;
    }

    private SysUser buildUser(Long id, String username, String realName, String dept, String role, Integer status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setRealName(realName);
        u.setDepartment(dept);
        u.setRole(role);
        u.setStatus(status);
        return u;
    }

    private PatientInfo buildPatient(Long id, Long creatorId, Integer deleted) {
        PatientInfo p = new PatientInfo();
        p.setId(id);
        p.setCreatorId(creatorId);
        p.setDeleted(deleted);
        return p;
    }
}
