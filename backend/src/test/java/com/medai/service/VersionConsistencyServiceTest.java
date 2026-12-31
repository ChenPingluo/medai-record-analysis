package com.medai.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medai.common.context.LoginUser;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.util.JwtUtil;
import com.medai.config.DeepSeekProperties;
import com.medai.config.JwtAuthInterceptor;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.dto.analysis.TriggerAnalysisReq;
import com.medai.dto.chat.ChatMessageVO;
import com.medai.dto.chat.ChatReplyVO;
import com.medai.dto.chat.SendChatReq;
import com.medai.dto.qc.HandleQcIssueReq;
import com.medai.dto.record.UpdateRecordReq;
import com.medai.dto.record.UpdateRecordVO;
import com.medai.dto.review.ReportListItemVO;
import com.medai.dto.review.ReportListQueryReq;
import com.medai.dto.review.SubmitReviewReq;
import com.medai.dto.stats.WorkbenchStatsVO;
import com.medai.entity.AiChatMessage;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;
import com.medai.entity.QcIssue;
import com.medai.entity.SysUser;
import com.medai.mapper.AiChatMessageMapper;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.QcIssueMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.impl.AiChatServiceImpl;
import com.medai.service.impl.AiModelConfigResolver;
import com.medai.service.impl.AnalysisTxHelper;
import com.medai.service.impl.MedicalRecordServiceImpl;
import com.medai.service.impl.ReviewServiceImpl;
import com.medai.service.impl.StatsServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.method.HandlerMethod;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 版本一致性（F01~F03）、归档只读（F04）、严格风险校验（F06）、版本隔离问答（F08）与停用即时拦截（F09）单元测试。
 */
class VersionConsistencyServiceTest {

    @BeforeAll
    static void initMybatisTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, MedicalRecord.class);
        TableInfoHelper.initTableInfo(assistant, MedicalRecordVersion.class);
        TableInfoHelper.initTableInfo(assistant, AnalysisReport.class);
        TableInfoHelper.initTableInfo(assistant, QcIssue.class);
        TableInfoHelper.initTableInfo(assistant, AiChatMessage.class);
        TableInfoHelper.initTableInfo(assistant, SysUser.class);
    }

    @BeforeEach
    void setDoctorUser() {
        UserContext.set(new LoginUser(2L, "dr_zhang", "张医生", "心内科", "DOCTOR"));
    }

    @AfterEach
    void clearContext() {
        UserContext.clear();
    }

    // ---------- F01: 修订新版本必须清空旧报告指针与旧风险 ----------
    @Test
    @SuppressWarnings("unchecked")
    void f01_updateRecordClearsOldReportAndRiskOnNewVersion() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);

        MedicalRecord existing = buildRecord(1001L, 2L, 2002L, 2, 3001L, "HIGH", "REVIEWED");
        MedicalRecordVersion v2 = buildVersion(2002L, 1001L, 2, "旧正文");

        when(recordMapper.selectById(1001L)).thenReturn(existing);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(existing);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        when(versionMapper.selectById(2002L)).thenReturn(v2);
        when(versionMapper.insert(any(MedicalRecordVersion.class))).thenAnswer(inv -> {
            MedicalRecordVersion nv = inv.getArgument(0);
            nv.setId(2005L);
            return 1;
        });
        when(recordMapper.update(eq(null), any(LambdaUpdateWrapper.class))).thenReturn(1);

        MedicalRecordServiceImpl service = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper, userMapper, reportMapper);
        UpdateRecordReq req = new UpdateRecordReq();
        req.setDepartment("测试科室");
        req.setVisitType("OUTPATIENT");
        req.setVisitDate(LocalDate.of(2026, 12, 20));
        req.setTitle("虚构新版本");
        req.setRawContent("新正文：主诉头痛三天。");
        req.setSourceType("MANUAL");
        setBaseline(req, existing);

        UpdateRecordVO vo = service.updateRecord(1001L, req);
        assertTrue(vo.getVersionCreated());
        assertEquals("DRAFT", vo.getStatus());
        assertEquals(2005L, vo.getVersionId());

        ArgumentCaptor<LambdaUpdateWrapper<MedicalRecord>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(recordMapper).update(eq(null), captor.capture());
        LambdaUpdateWrapper<MedicalRecord> wrapper = captor.getValue();
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("latest_report_id="), "必须显式置空 latest_report_id: " + sqlSet);
        assertTrue(sqlSet.contains("latest_risk_level="), "必须显式置空 latest_risk_level: " + sqlSet);
        Map<String, Object> params = wrapper.getParamNameValuePairs();
        assertTrue(params.containsValue(null), "SET 参数中应包含显式 NULL");
        assertTrue(wrapper.getSqlSegment().contains("current_version_id"), "WHERE 应包含 current_version_id 乐观条件");
        assertTrue(wrapper.getSqlSegment().contains("status"), "WHERE 应校验非 ANALYZING");

        // N02: 修订正文后必须将失效的 PENDING_REVIEW 报告置 SUPERSEDED（不触碰 REVIEWED）
        ArgumentCaptor<LambdaUpdateWrapper<AnalysisReport>> repCap = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(reportMapper).update(eq(null), repCap.capture());
        String repSet = repCap.getValue().getSqlSet();
        String repWhere = repCap.getValue().getSqlSegment();
        assertTrue(repSet.contains("status="), "应更新报告状态: " + repSet);
        assertTrue(repWhere.contains("record_id") && repWhere.contains("status"),
                "应限定 record_id 与 PENDING_REVIEW 状态: " + repWhere);
        assertTrue(repCap.getValue().getParamNameValuePairs().containsValue("PENDING_REVIEW"));
        assertTrue(repCap.getValue().getParamNameValuePairs().containsValue("SUPERSEDED"));
    }

    // ---------- N01: 过期编辑基准 expectedVersionId（正文与元数据分支）一律返回 409 ----------
    @Test
    @SuppressWarnings("unchecked")
    void n01_staleExpectedVersionIdRejectedForContentAndMetadata() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);

        MedicalRecord latest = buildRecord(1001L, 2L, 2007L, 5, null, null, "DRAFT");
        MedicalRecordVersion v5 = buildVersion(2007L, 1001L, 5, "甲页补录后的最新正文");
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        when(recordMapper.selectById(1001L)).thenReturn(latest);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(latest);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        when(versionMapper.selectById(2007L)).thenReturn(v5);

        MedicalRecordServiceImpl service = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper, userMapper, reportMapper);

        // 分支1：正文变化 + 旧基准 2006 → 409 且不创建新版本
        UpdateRecordReq contentReq = new UpdateRecordReq();
        contentReq.setDepartment("心内科");
        contentReq.setVisitType("OUTPATIENT");
        contentReq.setVisitDate(LocalDate.of(2026, 12, 20));
        contentReq.setTitle("乙页修改");
        contentReq.setRawContent("乙页补录后的正文");
        contentReq.setSourceType("MANUAL");
        contentReq.setExpectedVersionId(2006L);
        BusinessException ex1 = assertThrows(BusinessException.class, () -> service.updateRecord(1001L, contentReq));
        assertEquals(409, ex1.getCode());
        verify(versionMapper, never()).insert(any(MedicalRecordVersion.class));

        // 分支2：纯元数据变化 + 旧基准 2006 → 409 且不更新主表
        UpdateRecordReq metaReq = new UpdateRecordReq();
        metaReq.setDepartment("心内科");
        metaReq.setVisitType("OUTPATIENT");
        metaReq.setVisitDate(LocalDate.of(2026, 12, 20));
        metaReq.setTitle("乙页只改标题");
        metaReq.setRawContent("甲页补录后的最新正文");
        metaReq.setSourceType("MANUAL");
        metaReq.setExpectedVersionId(2006L);
        BusinessException ex2 = assertThrows(BusinessException.class, () -> service.updateRecord(1001L, metaReq));
        assertEquals(409, ex2.getCode());
        verify(recordMapper, never()).update(eq(null), any(LambdaUpdateWrapper.class));
        verify(reportMapper, never()).update(eq(null), any(LambdaUpdateWrapper.class));
    }

    // ---------- N04 / N05 / N03: 缺失基准返回400，元数据快照冲突返回409，占位摘要不误建新版本 ----------
    @Test
    @SuppressWarnings("unchecked")
    void n03_n04_n05_expectedVersionRequiredMetadataSnapshotAndRawHashCheck() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);

        MedicalRecord latest = buildRecord(1003L, 2L, 2004L, 1, 3003L, "MEDIUM", "PENDING_REVIEW");
        latest.setVisitType("OUTPATIENT");
        latest.setVisitDate(LocalDate.of(2026, 12, 27));
        MedicalRecordVersion v1 = buildVersion(2004L, 1003L, 1, "原始正文");
        v1.setContentHash("d4e5f60004d4e5f60004d4e5f60004d4e5f60004d4e5f60004d4e5f60004d4e5"); // 故意使用占位摘要
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        when(recordMapper.selectById(1003L)).thenReturn(latest);
        when(recordMapper.selectByIdForUpdate(1003L)).thenReturn(latest);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        when(versionMapper.selectById(2004L)).thenReturn(v1);
        when(recordMapper.update(eq(null), any(LambdaUpdateWrapper.class))).thenReturn(1);

        MedicalRecordServiceImpl service = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper, userMapper, reportMapper);

        // N04: 缺少 expectedVersionId 或 <= 0 → 400
        UpdateRecordReq missingReq = new UpdateRecordReq();
        missingReq.setDepartment("心内科");
        missingReq.setVisitType("OUTPATIENT");
        missingReq.setVisitDate(LocalDate.of(2026, 12, 27));
        missingReq.setTitle("测试标题");
        missingReq.setRawContent("原始正文");
        BusinessException exMissing = assertThrows(BusinessException.class, () -> service.updateRecord(1003L, missingReq));
        assertEquals(400, exMissing.getCode());
        missingReq.setExpectedVersionId(0L);
        BusinessException exZero = assertThrows(BusinessException.class, () -> service.updateRecord(1003L, missingReq));
        assertEquals(400, exZero.getCode());

        // N05: 正文未变、versionId 一致，但 expectedTitle 与数据库不一致 → 409
        UpdateRecordReq staleMeta = new UpdateRecordReq();
        staleMeta.setDepartment("心内科");
        staleMeta.setVisitType("OUTPATIENT");
        staleMeta.setVisitDate(LocalDate.of(2026, 12, 27));
        staleMeta.setTitle("乙标题");
        staleMeta.setRawContent("原始正文");
        setBaseline(staleMeta, latest);
        staleMeta.setExpectedTitle(null);
        assertEquals(400, assertThrows(BusinessException.class,
                () -> service.updateRecord(1003L, staleMeta)).getCode());
        staleMeta.setExpectedTitle("旧原标题");
        BusinessException exMeta = assertThrows(BusinessException.class, () -> service.updateRecord(1003L, staleMeta));
        assertEquals(409, exMeta.getCode());
        verify(recordMapper, never()).update(eq(null), any(LambdaUpdateWrapper.class));

        // N03: 存量占位摘要不符但实际正文相同 → 仅改标题，不创建新版本且不动报告指针
        UpdateRecordReq sameBody = new UpdateRecordReq();
        sameBody.setDepartment("心内科");
        sameBody.setVisitType("OUTPATIENT");
        sameBody.setVisitDate(LocalDate.of(2026, 12, 27));
        sameBody.setTitle("新标题");
        sameBody.setRawContent("原始正文");
        setBaseline(sameBody, latest);
        sameBody.setExpectedTitle("测试病历1003");
        UpdateRecordVO vo = service.updateRecord(1003L, sameBody);
        assertFalse(vo.getVersionCreated());
        assertEquals(2004L, vo.getVersionId());
        verify(versionMapper, never()).insert(any(MedicalRecordVersion.class));
        verify(reportMapper, never()).update(eq(null), any(LambdaUpdateWrapper.class));
    }

    // ---------- N02: 台账 reviewable 与 PENDING_REVIEW 筛选口径一致 ----------
    @Test
    @SuppressWarnings("unchecked")
    void n02_reportLedgerSetsReviewableAndGuardsPendingFilter() {
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        ReviewServiceImpl service = new ReviewServiceImpl(
                reportMapper, mock(QcIssueMapper.class), recordMapper, versionMapper,
                patientMapper, userMapper, new ObjectMapper());

        MedicalRecord rec = buildRecord(1001L, 2L, 2006L, 4, 3006L, "LOW", "PENDING_REVIEW");
        AnalysisReport stalePending = buildReport(3005L, 1001L, 2005L, "PENDING_REVIEW", "MEDIUM", 85);
        AnalysisReport currentPending = buildReport(3006L, 1001L, 2006L, "PENDING_REVIEW", "LOW", 95);
        AnalysisReport archived = buildReport(3001L, 1001L, 2002L, "REVIEWED", "HIGH", 72);

        Page<AnalysisReport> fakePage = new Page<>(1, 10);
        fakePage.setRecords(List.of(currentPending, stalePending, archived));
        fakePage.setTotal(3);

        when(recordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(rec));
        when(reportMapper.selectPage(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(fakePage);
        when(versionMapper.selectBatchIds(any())).thenReturn(List.of(
                buildVersion(2002L, 1001L, 2, ""),
                buildVersion(2005L, 1001L, 3, ""),
                buildVersion(2006L, 1001L, 4, "")));
        when(patientMapper.selectBatchIds(any())).thenReturn(List.of());

        ReportListQueryReq q = new ReportListQueryReq();
        q.setStatus("PENDING_REVIEW");
        var res = service.pageReports(q);

        ArgumentCaptor<LambdaQueryWrapper<AnalysisReport>> qCap = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(reportMapper).selectPage(any(Page.class), qCap.capture());
        assertTrue(qCap.getValue().getSqlSegment().contains("EXISTS"),
                "筛选 PENDING_REVIEW 时应追加 EXISTS 关联校验当前版本与最新报告指针");

        Map<Long, ReportListItemVO> byId = res.getList().stream()
                .collect(java.util.stream.Collectors.toMap(ReportListItemVO::getReportId, i -> i));
        assertTrue(Boolean.TRUE.equals(byId.get(3006L).getReviewable()));
        assertFalse(Boolean.TRUE.equals(byId.get(3005L).getReviewable()));
        assertFalse(Boolean.TRUE.equals(byId.get(3001L).getReviewable()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void f01_updateRecordConcurrentConflictThrows409() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        MedicalRecord existing = buildRecord(1001L, 2L, 2002L, 2, 3001L, "HIGH", "REVIEWED");
        MedicalRecordVersion v2 = buildVersion(2002L, 1001L, 2, "旧正文");
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        when(recordMapper.selectById(1001L)).thenReturn(existing);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(existing);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        when(versionMapper.selectById(2002L)).thenReturn(v2);
        when(versionMapper.insert(any(MedicalRecordVersion.class))).thenReturn(1);
        when(recordMapper.update(eq(null), any(LambdaUpdateWrapper.class))).thenReturn(0);

        MedicalRecordServiceImpl service = new MedicalRecordServiceImpl(
                recordMapper, versionMapper, patientMapper,
                userMapper, mock(AnalysisReportMapper.class));
        UpdateRecordReq req = new UpdateRecordReq();
        req.setDepartment("心内科");
        req.setVisitType("OUTPATIENT");
        req.setVisitDate(LocalDate.of(2026, 12, 20));
        req.setTitle("并发修订");
        req.setRawContent("并发新正文");
        req.setSourceType("MANUAL");
        setBaseline(req, existing);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateRecord(1001L, req));
        assertEquals(409, ex.getCode());
    }

    // ---------- F01: 统计看板只认当前版本的有效报告 ----------
    @Test
    @SuppressWarnings("unchecked")
    void f01_statsIgnoresStaleDraftAndHistoricalReportPointers() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);

        MedicalRecord dirtyDraft = buildRecord(1L, 2L, 102L, 2, 501L, "HIGH", "DRAFT");
        MedicalRecord stalePtr = buildRecord(2L, 2L, 202L, 2, 502L, "HIGH", "PENDING_REVIEW");
        MedicalRecord validHigh = buildRecord(3L, 2L, 301L, 1, 503L, "HIGH", "PENDING_REVIEW");

        AnalysisReport r501 = buildReport(501L, 1L, 101L, "REVIEWED", "HIGH", 40);
        AnalysisReport r502 = buildReport(502L, 2L, 201L, "PENDING_REVIEW", "HIGH", 50); // 指向旧版本 201
        AnalysisReport r503 = buildReport(503L, 3L, 301L, "PENDING_REVIEW", "HIGH", 80); // 有效当前报告

        when(recordMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(dirtyDraft, stalePtr, validHigh));
        when(reportMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(r501, r502, r503));
        when(patientMapper.selectCount(any())).thenReturn(3L);

        StatsServiceImpl statsService = new StatsServiceImpl(recordMapper, reportMapper, patientMapper);
        WorkbenchStatsVO stats = statsService.getWorkbenchStats();

        assertEquals(1L, stats.getOverview().getHighRiskCount());
        assertEquals(80.0, stats.getOverview().getAvgQcScore());
        WorkbenchStatsVO.TodoRecordItem draftTodo = stats.getTodoRecords().stream()
                .filter(i -> i.getRecordId().equals(1L)).findFirst().orElseThrow();
        assertNull(draftTodo.getLatestRiskLevel());
        assertNull(draftTodo.getLatestReportId());
    }

    /** 无有效样本和手工演示分数不能充当均值，实际生成的零分和满分均参与计算。 */
    @Test
    @SuppressWarnings("unchecked")
    void workbenchOnlyAveragesMeasuredScores() {
        MedicalRecordMapper records = mock(MedicalRecordMapper.class);
        AnalysisReportMapper reports = mock(AnalysisReportMapper.class);
        StatsServiceImpl stats = new StatsServiceImpl(records, reports, mock(PatientInfoMapper.class));
        when(records.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        assertNull(stats.getWorkbenchStats().getOverview().getAvgQcScore());

        MedicalRecord record = buildRecord(1L, 2L, 101L, 1, 501L, "HIGH", "REVIEWED");
        AnalysisReport report = buildReport(501L, 1L, 101L, "REVIEWED", "HIGH", 72);
        report.setSource("MOCK");
        when(records.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(record));
        when(reports.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(report));
        assertNull(stats.getWorkbenchStats().getOverview().getAvgQcScore());
        report.setRawAiResponse("{}");
        report.setQcSummaryScore(0);
        assertEquals(0.0, stats.getWorkbenchStats().getOverview().getAvgQcScore());
        report.setQcSummaryScore(100);
        assertEquals(100.0, stats.getWorkbenchStats().getOverview().getAvgQcScore());
    }

    // ---------- F02 / F04: 历史报告与已归档报告只读 ----------
    @Test
    void f02_f04_reviewAndQcHandleRejectHistoricalAndArchivedReports() {
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        QcIssueMapper qcMapper = mock(QcIssueMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        ReviewServiceImpl service = new ReviewServiceImpl(
                reportMapper, qcMapper, recordMapper, versionMapper,
                patientMapper, userMapper, new ObjectMapper());

        // 场景1：旧报告关联历史版本 2001，病历当前版本为 2005
        MedicalRecord rec = buildRecord(1001L, 2L, 2005L, 3, 3005L, "MEDIUM", "PENDING_REVIEW");
        AnalysisReport oldVerReport = buildReport(3001L, 1001L, 2001L, "PENDING_REVIEW", "HIGH", 70);
        when(reportMapper.selectById(3001L)).thenReturn(oldVerReport);
        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec);

        SubmitReviewReq req = new SubmitReviewReq();
        req.setDoctorComment("旧报告提交");
        BusinessException ex1 = assertThrows(BusinessException.class, () -> service.submitReview(3001L, req));
        assertEquals(409, ex1.getCode());

        QcIssue issue = new QcIssue();
        issue.setId(4001L);
        issue.setReportId(3001L);
        when(qcMapper.selectById(4001L)).thenReturn(issue);
        HandleQcIssueReq hReq = new HandleQcIssueReq();
        hReq.setHandleStatus("CONFIRMED");
        BusinessException ex2 = assertThrows(BusinessException.class, () -> service.handleQcIssue(4001L, hReq));
        assertEquals(409, ex2.getCode());

        // 场景2：已归档报告（REVIEWED）重复提交 → 409 只读拒绝（F04）
        MedicalRecord reviewedRec = buildRecord(1002L, 2L, 2003L, 1, 3002L, "MEDIUM", "REVIEWED");
        AnalysisReport reviewedReport = buildReport(3002L, 1002L, 2003L, "REVIEWED", "MEDIUM", 90);
        when(reportMapper.selectById(3002L)).thenReturn(reviewedReport);
        when(recordMapper.selectById(1002L)).thenReturn(reviewedRec);
        when(recordMapper.selectByIdForUpdate(1002L)).thenReturn(reviewedRec);
        BusinessException ex3 = assertThrows(BusinessException.class, () -> service.submitReview(3002L, req));
        assertEquals(409, ex3.getCode());
        verify(qcMapper, never()).update(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void f04_concurrentSecondSubmitReturns409() {
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        QcIssueMapper qcMapper = mock(QcIssueMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        ReviewServiceImpl service = new ReviewServiceImpl(
                reportMapper, qcMapper, recordMapper, mock(MedicalRecordVersionMapper.class),
                patientMapper, userMapper, new ObjectMapper());

        MedicalRecord rec = buildRecord(1001L, 2L, 2002L, 2, 3001L, "HIGH", "PENDING_REVIEW");
        AnalysisReport report = buildReport(3001L, 1001L, 2002L, "PENDING_REVIEW", "HIGH", 80);
        when(reportMapper.selectById(3001L)).thenReturn(report);
        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec);
        when(qcMapper.selectCount(any())).thenReturn(0L);
        when(reportMapper.update(eq(null), any(LambdaUpdateWrapper.class))).thenReturn(0); // 已被并发请求抢先归档

        SubmitReviewReq req = new SubmitReviewReq();
        req.setDoctorComment("并发提交");
        BusinessException ex = assertThrows(BusinessException.class, () -> service.submitReview(3001L, req));
        assertEquals(409, ex.getCode());
        verify(recordMapper, never()).update(eq(null), any(LambdaUpdateWrapper.class));
    }

    // ---------- F03 / F06: 禁止分析历史版本，迟到响应不覆盖新版本，非法风险返回502 ----------
    @Test
    void f03_f06_analysisTxHelperGuardsVersionAndRiskLevel() {
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        AiModelConfigResolver resolver = mock(AiModelConfigResolver.class);
        QcEvaluateService qcService = mock(QcEvaluateService.class);

        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));

        AnalysisTxHelper helper = new AnalysisTxHelper(
                versionMapper, recordMapper, patientMapper, reportMapper, userMapper,
                resolver, qcService, new ObjectMapper());

        MedicalRecord rec = buildRecord(1001L, 2L, 2005L, 3, null, null, "DRAFT");
        MedicalRecordVersion oldVer = buildVersion(2001L, 1001L, 1, "历史版本");
        when(versionMapper.selectById(2001L)).thenReturn(oldVer);
        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec);

        BusinessException oldEx = assertThrows(BusinessException.class,
                () -> helper.prepareAnalysis(2001L, new TriggerAnalysisReq()));
        assertEquals(409, oldEx.getCode());

        // 迟到成功响应：上下文是旧版本 2002，数据库当前已是 2005 → 409 丢弃，不替代报告也不改主表
        MedicalRecord oldSnap = buildRecord(1001L, 2L, 2002L, 2, null, null, "ANALYZING");
        MedicalRecordVersion v2 = buildVersion(2002L, 1001L, 2, "旧版本2");
        AnalysisTxHelper.AnalysisContext ctx = new AnalysisTxHelper.AnalysisContext(
                oldSnap, v2, new PatientInfo(), new PromptTemplate());
        AiAnalysisPayload validPayload = new AiAnalysisPayload();
        validPayload.setRiskLevel("HIGH");
        validPayload.setSummary("摘要");
        DeepSeekClientService.DeepSeekResult aiRes =
                new DeepSeekClientService.DeepSeekResult(validPayload, "{}", "REAL", "deepseek-chat", 100);

        BusinessException staleEx = assertThrows(BusinessException.class,
                () -> helper.saveAnalysisResult(ctx, aiRes, validPayload, System.currentTimeMillis()));
        assertEquals(409, staleEx.getCode());
        verify(reportMapper, never()).insert(any(AnalysisReport.class));

        // 非法 riskLevel → 502（不静默归 MEDIUM）
        AiAnalysisPayload badPayload = new AiAnalysisPayload();
        badPayload.setRiskLevel("INVALID");
        BusinessException riskEx = assertThrows(BusinessException.class,
                () -> helper.saveAnalysisResult(ctx, aiRes, badPayload, System.currentTimeMillis()));
        assertEquals(502, riskEx.getCode());

        // markAnalysisFailed 必须限定 current_version_id
        helper.markAnalysisFailed(1001L, 2002L);
        ArgumentCaptor<UpdateWrapper<MedicalRecord>> failCap = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(recordMapper).update(eq(null), failCap.capture());
        assertTrue(failCap.getValue().getSqlSegment().contains("current_version_id"));
    }

    // ---------- F08: 问答历史按 versionId 隔离，列表标注 versionNo ----------
    @Test
    @SuppressWarnings("unchecked")
    void f08_chatFiltersHistoryByVersionAndLabelsVersionNo() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        AiChatMessageMapper chatMapper = mock(AiChatMessageMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        DeepSeekProperties props = new DeepSeekProperties();
        props.setMockEnabled(false);
        DeepSeekClientService deepSeek = mock(DeepSeekClientService.class);
        AiModelConfigResolver resolver = mock(AiModelConfigResolver.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        MedicalRecord rec = buildRecord(1001L, 2L, 2002L, 2, null, null, "DRAFT");
        MedicalRecordVersion v1 = buildVersion(2001L, 1001L, 1, "旧版：患者对青霉素过敏");
        MedicalRecordVersion v2 = buildVersion(2002L, 1001L, 2, "新版：患者否认任何过敏史");
        PatientInfo patient = buildPatient(101L, "王测试");
        patient.setGender("MALE");
        patient.setAge(40);
        PromptTemplate tpl = new PromptTemplate();
        tpl.setId(1L);
        tpl.setModelName("unified-model-1");

        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec);
        when(versionMapper.selectById(2002L)).thenReturn(v2);
        when(versionMapper.selectBatchIds(any())).thenReturn(List.of(v1, v2));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(patient);
        when(resolver.resolveActiveTemplate(null)).thenReturn(tpl);
        when(resolver.resolveEffectiveModel(tpl)).thenReturn(
                new AiModelConfigResolver.EffectiveModel("unified-model-1", "TEMPLATE", "Prompt 模板", 1L, "默认", "deepseek-chat"));
        when(chatMapper.insert(any(AiChatMessage.class))).thenAnswer(inv -> {
            AiChatMessage m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(m.getRole().equals("user") ? 900L : 901L);
            }
            return 1;
        });
        when(chatMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(deepSeek.chat(any(), eq("unified-model-1"), any())).thenReturn(
                new DeepSeekClientService.ChatResult("新版无过敏史", "REAL", "unified-model-1"));

        AiChatServiceImpl chatService = new AiChatServiceImpl(
                recordMapper, versionMapper, patientMapper, chatMapper, userMapper, props, deepSeek, resolver, txManager);
        SendChatReq req = new SendChatReq();
        req.setVersionId(2002L);
        req.setQuestion("王测试有过敏史吗？");
        ChatReplyVO reply = chatService.sendChat(1001L, req);

        assertEquals("unified-model-1", reply.getModelName());
        assertEquals(2, reply.getVersionNo());

        // 验证查历史 SQL 包含 version_id 过滤条件
        ArgumentCaptor<LambdaQueryWrapper<AiChatMessage>> histCap = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(chatMapper).selectList(histCap.capture());
        assertTrue(histCap.getValue().getSqlSegment().contains("version_id"),
                "模型历史查询必须按 version_id 过滤: " + histCap.getValue().getSqlSegment());

        // 验证外发消息不含患者姓名
        ArgumentCaptor<List<Map<String, String>>> msgCap = ArgumentCaptor.forClass(List.class);
        verify(deepSeek).chat(msgCap.capture(), eq("unified-model-1"), any());
        for (Map<String, String> m : msgCap.getValue()) {
            assertFalse(m.get("content").contains("王测试"), "外发消息不应包含患者姓名");
        }

        // listChats 返回跨版本记录并标注 versionNo
        AiChatMessage m1 = new AiChatMessage();
        m1.setId(1L);
        m1.setRecordId(1001L);
        m1.setVersionId(2001L);
        m1.setRole("user");
        m1.setContent("旧提问");
        AiChatMessage m2 = new AiChatMessage();
        m2.setId(2L);
        m2.setRecordId(1001L);
        m2.setVersionId(2002L);
        m2.setRole("assistant");
        m2.setContent("新回答");
        when(chatMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(m1, m2));
        List<ChatMessageVO> all = chatService.listChats(1001L);
        assertEquals(2, all.size());
        assertEquals(1, all.get(0).getVersionNo());
        assertEquals(2, all.get(1).getVersionNo());
    }

    // ---------- F09: 账号停用后旧 JWT 立即失效 ----------
    @Test
    @SuppressWarnings("unchecked")
    void f09_disabledUserJwtRejectedImmediately() throws Exception {
        UserContext.clear();
        JwtUtil jwtUtil = new JwtUtil("unit-test-secret-key-must-be-at-least-32-bytes-long-1234", 3600L);

        String token = jwtUtil.generateToken(3L, "dr_li", "DOCTOR", "李医生", "呼吸科");
        SysUserMapper userMapper = mock(SysUserMapper.class);
        SysUser disabled = new SysUser();
        disabled.setId(3L);
        disabled.setUsername("dr_li");
        disabled.setRole("DOCTOR");
        disabled.setStatus(0);
        when(userMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(disabled);

        JwtAuthInterceptor interceptor = new JwtAuthInterceptor(jwtUtil, new ObjectMapper(), userMapper);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/records");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        HandlerMethod handler = new HandlerMethod(this, VersionConsistencyServiceTest.class.getDeclaredMethod("dummyHandler"));

        boolean allowed = interceptor.preHandle(req, resp, handler);
        assertFalse(allowed);
        assertTrue(resp.getContentAsString().contains("\"code\":401"));
        assertNull(UserContext.get());
    }

    @SuppressWarnings("unused")
    public void dummyHandler() {
    }

    private MedicalRecord buildRecord(Long id, Long doctorId, Long curVerId, int curVerNo,
                                      Long latestReportId, String risk, String status) {
        MedicalRecord r = new MedicalRecord();
        r.setId(id);
        r.setRecordNo("MR" + id);
        r.setPatientId(101L);
        r.setDoctorId(doctorId);
        r.setDepartment("心内科");
        r.setVisitType("OUTPATIENT");
        r.setVisitDate(LocalDate.of(2026, 12, 27));
        r.setTitle("测试病历" + id);
        r.setCurrentVersionId(curVerId);
        r.setCurrentVersionNo(curVerNo);
        r.setLatestReportId(latestReportId);
        r.setLatestRiskLevel(risk);
        r.setStatus(status);
        r.setCreatedAt(LocalDateTime.now());
        r.setUpdatedAt(LocalDateTime.now());
        return r;
    }

    private MedicalRecordVersion buildVersion(Long id, Long recordId, int versionNo, String raw) {
        MedicalRecordVersion v = new MedicalRecordVersion();
        v.setId(id);
        v.setRecordId(recordId);
        v.setVersionNo(versionNo);
        v.setRawContent(raw);
        return v;
    }

    private AnalysisReport buildReport(Long id, Long recordId, Long versionId,
                                       String status, String risk, int qcScore) {
        AnalysisReport a = new AnalysisReport();
        a.setId(id);
        a.setRecordId(recordId);
        a.setVersionId(versionId);
        a.setStatus(status);
        a.setRiskLevel(risk);
        a.setQcSummaryScore(qcScore);
        a.setCreatedAt(LocalDateTime.now());
        return a;
    }

    private void setBaseline(UpdateRecordReq req, MedicalRecord record) {
        req.setExpectedVersionId(record.getCurrentVersionId());
        req.setExpectedDepartment(record.getDepartment());
        req.setExpectedVisitType(record.getVisitType());
        req.setExpectedVisitDate(record.getVisitDate());
        req.setExpectedTitle(record.getTitle());
    }

    private SysUser buildUser(Long id, String role, int status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setRole(role);
        u.setStatus(status);
        return u;
    }

    private PatientInfo buildPatient(Long id, String name) {
        PatientInfo p = new PatientInfo();
        p.setId(id);
        p.setName(name);
        return p;
    }

    // ---------- §3.3.2 并发锁顺序与交接/停用即时拦截回归 ----------
    @Test
    void lockOrder_analysisTxHelperEnforcesOrderAndRejectsDisabledOrTransferred() {
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        AiModelConfigResolver resolver = mock(AiModelConfigResolver.class);
        QcEvaluateService qcService = mock(QcEvaluateService.class);

        AnalysisTxHelper helper = new AnalysisTxHelper(
                versionMapper, recordMapper, patientMapper, reportMapper, userMapper,
                resolver, qcService, new ObjectMapper());

        MedicalRecordVersion v2 = buildVersion(2002L, 1001L, 2, "正文");
        MedicalRecord rec = buildRecord(1001L, 2L, 2002L, 2, null, null, "DRAFT");
        when(versionMapper.selectById(2002L)).thenReturn(v2);
        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "患者甲"));
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec);
        when(resolver.resolveActiveTemplate(null)).thenReturn(new PromptTemplate());
        when(reportMapper.selectCount(any())).thenReturn(0L);
        when(recordMapper.update(eq(null), any(UpdateWrapper.class))).thenReturn(1);

        helper.prepareAnalysis(2002L, new TriggerAnalysisReq());
        InOrder order = inOrder(userMapper, patientMapper, recordMapper);
        order.verify(userMapper).selectByIdForUpdate(2L);
        order.verify(patientMapper).selectByIdForUpdate(101L);
        order.verify(recordMapper).selectByIdForUpdate(1001L);

        // 停用用户发起 prepareAnalysis → 401
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 0));
        assertEquals(401, assertThrows(BusinessException.class,
                () -> helper.prepareAnalysis(2002L, new TriggerAnalysisReq())).getCode());

        // 锁后 patientId 发生变化 → 409
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        MedicalRecord movedPatientRec = buildRecord(1001L, 2L, 2002L, 2, null, null, "DRAFT");
        movedPatientRec.setPatientId(999L);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(movedPatientRec);
        assertEquals(409, assertThrows(BusinessException.class,
                () -> helper.prepareAnalysis(2002L, new TriggerAnalysisReq())).getCode());

        // saveAnalysisResult：停用前发出的旧请求落库 → 401；交接后旧医生落库 → 403；patientId 变化 → 409
        MedicalRecord analyzingRec = buildRecord(1001L, 2L, 2002L, 2, null, null, "ANALYZING");
        AnalysisTxHelper.AnalysisContext ctx = new AnalysisTxHelper.AnalysisContext(
                analyzingRec, v2, buildPatient(101L, "患者甲"), new PromptTemplate());
        AiAnalysisPayload payload = new AiAnalysisPayload();
        payload.setRiskLevel("LOW");
        DeepSeekClientService.DeepSeekResult aiRes =
                new DeepSeekClientService.DeepSeekResult(payload, "{}", "REAL", "deepseek-chat", 50);

        when(recordMapper.selectById(1001L)).thenReturn(analyzingRec);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 0));
        assertEquals(401, assertThrows(BusinessException.class,
                () -> helper.saveAnalysisResult(ctx, aiRes, payload, System.currentTimeMillis())).getCode());

        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        MedicalRecord transferred = buildRecord(1001L, 3L, 2002L, 2, null, null, "ANALYZING");
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(transferred);
        assertEquals(403, assertThrows(BusinessException.class,
                () -> helper.saveAnalysisResult(ctx, aiRes, payload, System.currentTimeMillis())).getCode());

        MedicalRecord changedPatient = buildRecord(1001L, 2L, 2002L, 2, null, null, "ANALYZING");
        changedPatient.setPatientId(888L);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(changedPatient);
        assertEquals(409, assertThrows(BusinessException.class,
                () -> helper.saveAnalysisResult(ctx, aiRes, payload, System.currentTimeMillis())).getCode());
        verify(reportMapper, never()).insert(any(AnalysisReport.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void lockOrder_aiChatSplitsTwoShortTransactionsAndDiscardsOnRevokeOrDisable() {
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        AiChatMessageMapper chatMapper = mock(AiChatMessageMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        DeepSeekProperties props = new DeepSeekProperties();
        props.setMockEnabled(false);
        DeepSeekClientService deepSeek = mock(DeepSeekClientService.class);
        AiModelConfigResolver resolver = mock(AiModelConfigResolver.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus tx1 = new SimpleTransactionStatus();
        TransactionStatus tx2 = new SimpleTransactionStatus();
        when(txManager.getTransaction(any())).thenReturn(tx1, tx2);

        MedicalRecord rec = buildRecord(1001L, 2L, 2002L, 2, null, null, "DRAFT");
        MedicalRecord transferred = buildRecord(1001L, 3L, 2002L, 2, null, null, "DRAFT");
        MedicalRecordVersion v2 = buildVersion(2002L, 1001L, 2, "病历正文");
        PromptTemplate tpl = new PromptTemplate();
        tpl.setId(1L);
        tpl.setModelName("deepseek-chat");

        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec, transferred);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "李患者"));
        when(versionMapper.selectById(2002L)).thenReturn(v2);
        when(resolver.resolveActiveTemplate(null)).thenReturn(tpl);
        when(resolver.resolveEffectiveModel(tpl)).thenReturn(
                new AiModelConfigResolver.EffectiveModel("deepseek-chat", "TEMPLATE", "模板", 1L, "默认", "deepseek-chat"));
        AtomicInteger idSeq = new AtomicInteger(100);
        when(chatMapper.insert(any(AiChatMessage.class))).thenAnswer(inv -> {
            inv.getArgument(0, AiChatMessage.class).setId((long) idSeq.incrementAndGet());
            return 1;
        });
        when(chatMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(deepSeek.chat(any(), eq("deepseek-chat"), any())).thenReturn(
                new DeepSeekClientService.ChatResult("回复", "REAL", "deepseek-chat"));

        AiChatServiceImpl service = new AiChatServiceImpl(
                recordMapper, versionMapper, patientMapper, chatMapper, userMapper, props, deepSeek, resolver, txManager);
        SendChatReq req = new SendChatReq();
        req.setVersionId(2002L);
        req.setQuestion("请总结病情");

        BusinessException ex = assertThrows(BusinessException.class, () -> service.sendChat(1001L, req));
        assertEquals(403, ex.getCode());

        // 短事务1必须在 AI 调用前提交释放行锁，短事务2在 AI 调用后开启并因 403 回滚，仅插入 userMsg
        InOrder order = inOrder(txManager, userMapper, patientMapper, recordMapper, deepSeek);
        order.verify(txManager).getTransaction(any());
        order.verify(userMapper).selectByIdForUpdate(2L);
        order.verify(patientMapper).selectByIdForUpdate(101L);
        order.verify(recordMapper).selectByIdForUpdate(1001L);
        order.verify(txManager).commit(tx1);
        order.verify(deepSeek).chat(any(), eq("deepseek-chat"), any());
        order.verify(txManager).getTransaction(any());
        order.verify(userMapper).selectByIdForUpdate(2L);
        order.verify(patientMapper).selectByIdForUpdate(101L);
        order.verify(recordMapper).selectByIdForUpdate(1001L);
        order.verify(txManager).rollback(tx2);
        verify(chatMapper, times(1)).insert(any(AiChatMessage.class));

        // clearChats 锁后用户停用 → 401 且不删除消息
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 0));
        assertEquals(401, assertThrows(BusinessException.class, () -> service.clearChats(1001L)).getCode());
        verify(chatMapper, never()).delete(any());
    }

    @Test
    void lockOrder_reviewServiceEnforcesOrderAndPostLockChecks() {
        AnalysisReportMapper reportMapper = mock(AnalysisReportMapper.class);
        QcIssueMapper qcMapper = mock(QcIssueMapper.class);
        MedicalRecordMapper recordMapper = mock(MedicalRecordMapper.class);
        MedicalRecordVersionMapper versionMapper = mock(MedicalRecordVersionMapper.class);
        PatientInfoMapper patientMapper = mock(PatientInfoMapper.class);
        SysUserMapper userMapper = mock(SysUserMapper.class);
        ReviewServiceImpl service = new ReviewServiceImpl(
                reportMapper, qcMapper, recordMapper, versionMapper,
                patientMapper, userMapper, new ObjectMapper());

        MedicalRecord rec = buildRecord(1001L, 2L, 2002L, 2, 3001L, "HIGH", "PENDING_REVIEW");
        AnalysisReport report = buildReport(3001L, 1001L, 2002L, "PENDING_REVIEW", "HIGH", 70);
        when(reportMapper.selectById(3001L)).thenReturn(report);
        when(recordMapper.selectById(1001L)).thenReturn(rec);
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(rec);
        when(qcMapper.selectCount(any())).thenReturn(1L);

        SubmitReviewReq req = new SubmitReviewReq();
        req.setDoctorComment("复核意见");
        BusinessException highEx = assertThrows(BusinessException.class, () -> service.submitReview(3001L, req));
        assertEquals(409, highEx.getCode());
        assertEquals("尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档", highEx.getMessage());

        InOrder order = inOrder(userMapper, patientMapper, recordMapper);
        order.verify(userMapper).selectByIdForUpdate(2L);
        order.verify(patientMapper).selectByIdForUpdate(101L);
        order.verify(recordMapper).selectByIdForUpdate(1001L);

        // 停用 → 401；患者已删 → 404；锁后 patientId 变更 → 409；交接 → 403
        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 0));
        assertEquals(401, assertThrows(BusinessException.class, () -> service.submitReview(3001L, req)).getCode());

        when(userMapper.selectByIdForUpdate(2L)).thenReturn(buildUser(2L, "DOCTOR", 1));
        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(null);
        assertEquals(404, assertThrows(BusinessException.class, () -> service.submitReview(3001L, req)).getCode());

        when(patientMapper.selectByIdForUpdate(101L)).thenReturn(buildPatient(101L, "测试患者"));
        MedicalRecord movedPatient = buildRecord(1001L, 2L, 2002L, 2, 3001L, "HIGH", "PENDING_REVIEW");
        movedPatient.setPatientId(999L);
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(movedPatient);
        assertEquals(409, assertThrows(BusinessException.class, () -> service.submitReview(3001L, req)).getCode());

        MedicalRecord handedOver = buildRecord(1001L, 3L, 2002L, 2, 3001L, "HIGH", "PENDING_REVIEW");
        when(recordMapper.selectByIdForUpdate(1001L)).thenReturn(handedOver);
        assertEquals(403, assertThrows(BusinessException.class, () -> service.submitReview(3001L, req)).getCode());
    }

    @Test
    void editVersionIdMustBeAnIntegerBeforeBinding() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        assertEquals(2002L, mapper.readValue("{\"expectedVersionId\":2002}", UpdateRecordReq.class)
                .getExpectedVersionId());
        assertThrows(com.fasterxml.jackson.databind.JsonMappingException.class,
                () -> mapper.readValue("{\"expectedVersionId\":2002.9}", UpdateRecordReq.class));
    }
}
