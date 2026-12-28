package com.medai.service;

import com.medai.config.DeepSeekProperties;
import com.medai.dto.admin.vo.AdminDashboardVO;
import com.medai.mapper.AdminDashboardMapper;
import com.medai.service.impl.AdminDashboardServiceImpl;
import com.medai.service.impl.AiModelConfigResolver;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * UT-08：后台管理总控台统计口径单元测试。
 */
class AdminDashboardServiceTest {

    private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private AdminDashboardMapper mapper;
    private DeepSeekProperties properties;
    private AiModelConfigResolver modelResolver;
    private AdminDashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(AdminDashboardMapper.class);
        properties = new DeepSeekProperties();
        properties.setMockEnabled(true);
        properties.setModel("deepseek-chat");
        modelResolver = mock(AiModelConfigResolver.class);
        when(modelResolver.resolveDefaultEffectiveModel()).thenReturn(
                new AiModelConfigResolver.EffectiveModel(
                        "deepseek-chat", "TEMPLATE", "Prompt 模板", 1L, "默认模板", "deepseek-chat"));
        service = new AdminDashboardServiceImpl(mapper, properties, modelResolver);
    }

    @Test
    void zeroDataPreventsDivisionByZeroAndFillsSevenDays() {
        AdminDashboardMapper.UserCountRow users = new AdminDashboardMapper.UserCountRow();
        AdminDashboardMapper.PatientCountRow patients = new AdminDashboardMapper.PatientCountRow();
        AdminDashboardMapper.RecordCountRow records = new AdminDashboardMapper.RecordCountRow();
        AdminDashboardMapper.RecentAnalysisStatsRow aiStats = new AdminDashboardMapper.RecentAnalysisStatsRow();
        AdminDashboardMapper.ChatStatsRow chatStats = new AdminDashboardMapper.ChatStatsRow();
        AdminDashboardMapper.LogStatsRow logStats = new AdminDashboardMapper.LogStatsRow();

        when(mapper.selectUserCounts()).thenReturn(users);
        when(mapper.selectPatientCounts()).thenReturn(patients);
        when(mapper.selectRecordCounts()).thenReturn(records);
        when(mapper.selectGlobalAvgQcScore()).thenReturn(null);
        when(mapper.countTotalAnalyses()).thenReturn(0L);
        when(mapper.selectRecentAnalysisStats(any(), any())).thenReturn(aiStats);
        when(mapper.selectChatStats(any(), any())).thenReturn(chatStats);
        when(mapper.selectRecentLogStats(any(), any())).thenReturn(logStats);
        when(mapper.selectDepartmentQcStats()).thenReturn(List.of());
        when(mapper.selectTopQcIssues()).thenReturn(List.of());
        when(mapper.selectDailyAnalysisTrend(any(), any())).thenReturn(List.of());
        when(mapper.selectDailyChatTrend(any(), any())).thenReturn(List.of());
        when(mapper.selectDailyFailLogTrend(any(), any())).thenReturn(List.of());
        when(mapper.selectAllDoctors()).thenReturn(List.of());
        when(mapper.selectRecentFailLogs()).thenReturn(List.of());

        AdminDashboardVO vo = service.getDashboard();

        assertEquals(0.0, vo.getSystemOverview().getArchiveRate());
        assertEquals(100.0, vo.getSystemOverview().getAvgQcScore());
        assertEquals(0.0, vo.getAiOverview().getRecent7dFailRate());
        assertNull(vo.getAiOverview().getAvgDurationMs());
        assertTrue(vo.getAiOverview().isMockEnabled());
        assertEquals("deepseek-chat", vo.getAiOverview().getEffectiveModelName());
        assertEquals("Prompt 模板", vo.getAiOverview().getModelSourceLabel());
        assertEquals(7, vo.getDailySystemTrend().size());
        for (AdminDashboardVO.DailySystemTrendItem day : vo.getDailySystemTrend()) {
            assertEquals(0L, day.getAnalysisCount());
            assertEquals(0L, day.getChatCount());
            assertEquals(0L, day.getFailLogCount());
        }
    }

    @Test
    void calculatesArchiveRateFailRateDistinctTopIssuesAndTrendZeroFill() {
        AdminDashboardMapper.UserCountRow users = new AdminDashboardMapper.UserCountRow();
        users.setTotalUsers(3);
        users.setTotalDoctors(2);
        users.setActiveDoctors(1);
        users.setDisabledUsers(1);
        users.setAdminCount(1);

        AdminDashboardMapper.PatientCountRow patients = new AdminDashboardMapper.PatientCountRow();
        patients.setTotalPatients(4);
        patients.setDeletedPatients(1);

        // 4 份在用病历中 1 份归档，另有 2 份已删除病历不计入归档率分母
        AdminDashboardMapper.RecordCountRow records = new AdminDashboardMapper.RecordCountRow();
        records.setTotalRecords(4);
        records.setReviewedRecords(1);
        records.setPendingReviewRecords(2);
        records.setDeletedRecords(2);

        AdminDashboardMapper.RecentAnalysisStatsRow aiStats = new AdminDashboardMapper.RecentAnalysisStatsRow();
        aiStats.setRecent7dAnalyses(5);
        aiStats.setRealAnalysisCount(2);
        aiStats.setMockAnalysisCount(3);
        aiStats.setAvgDurationMs(1420);

        AdminDashboardMapper.ChatStatsRow chatStats = new AdminDashboardMapper.ChatStatsRow();
        chatStats.setTotalChatMessages(10);
        chatStats.setRecent7dChatMessages(6);

        // 8 条日志中 1 条失败 -> 12.5%
        AdminDashboardMapper.LogStatsRow logStats = new AdminDashboardMapper.LogStatsRow();
        logStats.setRecent7dLogCount(8);
        logStats.setRecent7dFailCount(1);

        AdminDashboardMapper.DeptQcRawRow dept1 = new AdminDashboardMapper.DeptQcRawRow();
        dept1.setDepartment("心血管内科");
        dept1.setRecordCount(3);
        dept1.setPendingReviewCount(2);
        dept1.setReviewedCount(1);
        dept1.setHighRiskCount(1);
        dept1.setAvgQcScore(78.44);

        AdminDashboardMapper.DeptQcRawRow dept2 = new AdminDashboardMapper.DeptQcRawRow();
        dept2.setDepartment("呼吸内科");
        dept2.setRecordCount(1);
        dept2.setPendingReviewCount(0);
        dept2.setReviewedCount(0);
        dept2.setHighRiskCount(0);
        dept2.setAvgQcScore(null);

        // 同一 ruleCode（AI_QC_GENERAL）不同 title 必须保持独立条目展示，不得合并
        List<AdminDashboardVO.TopQcIssueItem> topIssues = List.of(
                new AdminDashboardVO.TopQcIssueItem("AI_QC_GENERAL", "主诉持续时间表述模糊", "AI", "MEDIUM", 3, 2),
                new AdminDashboardVO.TopQcIssueItem("AI_QC_GENERAL", "缺少既往过敏史复核", "AI", "HIGH", 2, 1)
        );

        LocalDate today = LocalDate.now(BEIJING_ZONE);
        String todayStr = today.format(DATE_FORMAT);
        String threeDaysAgoStr = today.minusDays(3).format(DATE_FORMAT);

        AdminDashboardMapper.DailyCountRow analysisToday = new AdminDashboardMapper.DailyCountRow();
        analysisToday.setStatDate(todayStr);
        analysisToday.setCnt(4);

        AdminDashboardMapper.DailyCountRow chatThreeDaysAgo = new AdminDashboardMapper.DailyCountRow();
        chatThreeDaysAgo.setStatDate(threeDaysAgoStr);
        chatThreeDaysAgo.setCnt(6);

        AdminDashboardMapper.DailyCountRow failToday = new AdminDashboardMapper.DailyCountRow();
        failToday.setStatDate(todayStr);
        failToday.setCnt(1);

        AdminDashboardMapper.DoctorBaseRow d1 = new AdminDashboardMapper.DoctorBaseRow();
        d1.setUserId(2L);
        d1.setUsername("dr_zhang");
        d1.setRealName("张明远");
        d1.setDepartment("心血管内科");
        d1.setStatus(1);

        AdminDashboardMapper.DoctorBaseRow d2 = new AdminDashboardMapper.DoctorBaseRow();
        d2.setUserId(3L);
        d2.setUsername("dr_li");
        d2.setRealName("李静雅");
        d2.setDepartment("呼吸内科");
        d2.setStatus(0);

        AdminDashboardMapper.DoctorPatientCountRow p1 = new AdminDashboardMapper.DoctorPatientCountRow();
        p1.setDoctorId(2L);
        p1.setPatientCount(3);

        AdminDashboardMapper.DoctorRecordStatsRow r1 = new AdminDashboardMapper.DoctorRecordStatsRow();
        r1.setDoctorId(2L);
        r1.setRecordCount(4);
        r1.setReviewedCount(1);
        r1.setAvgQcScore(81.5);

        AdminDashboardVO.RecentFailLogItem failItem = new AdminDashboardVO.RecentFailLogItem();
        failItem.setId(99L);
        failItem.setRequestId("req-99");
        failItem.setStatus("FAIL");
        failItem.setCreatedAt(LocalDateTime.now(BEIJING_ZONE));

        when(mapper.selectUserCounts()).thenReturn(users);
        when(mapper.selectPatientCounts()).thenReturn(patients);
        when(mapper.selectRecordCounts()).thenReturn(records);
        when(mapper.selectGlobalAvgQcScore()).thenReturn(78.44);
        when(mapper.countTotalAnalyses()).thenReturn(12L);
        when(mapper.selectRecentAnalysisStats(any(), any())).thenReturn(aiStats);
        when(mapper.selectChatStats(any(), any())).thenReturn(chatStats);
        when(mapper.selectRecentLogStats(any(), any())).thenReturn(logStats);
        when(mapper.selectDepartmentQcStats()).thenReturn(List.of(dept1, dept2));
        when(mapper.selectTopQcIssues()).thenReturn(topIssues);
        when(mapper.selectDailyAnalysisTrend(any(), any())).thenReturn(List.of(analysisToday));
        when(mapper.selectDailyChatTrend(any(), any())).thenReturn(List.of(chatThreeDaysAgo));
        when(mapper.selectDailyFailLogTrend(any(), any())).thenReturn(List.of(failToday));
        when(mapper.selectAllDoctors()).thenReturn(List.of(d1, d2));
        when(mapper.selectActivePatientCountsByDoctor()).thenReturn(List.of(p1));
        when(mapper.selectActiveRecordStatsByDoctor()).thenReturn(List.of(r1));
        when(mapper.selectRecentFailLogs()).thenReturn(List.of(failItem));

        AdminDashboardVO vo = service.getDashboard();

        assertEquals(25.0, vo.getSystemOverview().getArchiveRate());
        assertEquals(78.4, vo.getSystemOverview().getAvgQcScore());
        assertEquals(12.5, vo.getAiOverview().getRecent7dFailRate());
        assertEquals(12L, vo.getAiOverview().getTotalAnalyses());
        assertEquals(1420, vo.getAiOverview().getAvgDurationMs());

        // 科室均分与空样本 null
        assertEquals(2, vo.getDepartmentQcStats().size());
        assertEquals(33.3, vo.getDepartmentQcStats().get(0).getArchiveRate());
        assertEquals(78.4, vo.getDepartmentQcStats().get(0).getAvgQcScore());
        assertNull(vo.getDepartmentQcStats().get(1).getAvgQcScore());

        // 高频缺陷保留同编码不同标题两条独立记录
        assertEquals(2, vo.getTopQcIssues().size());
        assertEquals("主诉持续时间表述模糊", vo.getTopQcIssues().get(0).getTitle());
        assertEquals("缺少既往过敏史复核", vo.getTopQcIssues().get(1).getTitle());

        // 趋势严格 7 天升序，缺失日补零
        List<AdminDashboardVO.DailySystemTrendItem> trend = vo.getDailySystemTrend();
        assertEquals(7, trend.size());
        assertEquals(today.minusDays(6).format(DATE_FORMAT), trend.get(0).getDate());
        assertEquals(todayStr, trend.get(6).getDate());
        assertEquals(4L, trend.get(6).getAnalysisCount());
        assertEquals(1L, trend.get(6).getFailLogCount());
        assertEquals(6L, trend.get(3).getChatCount());
        assertEquals(0L, trend.get(0).getAnalysisCount());

        // 医生在管工作量合并准确（停用医生无病历时为 0 / null）
        assertEquals(2, vo.getDoctorWorkload().size());
        AdminDashboardVO.DoctorWorkloadItem w1 = vo.getDoctorWorkload().get(0);
        assertEquals("dr_zhang", w1.getUsername());
        assertEquals(3L, w1.getPatientCount());
        assertEquals(4L, w1.getRecordCount());
        assertEquals(25.0, w1.getArchiveRate());
        assertEquals(81.5, w1.getAvgQcScore());

        AdminDashboardVO.DoctorWorkloadItem w2 = vo.getDoctorWorkload().get(1);
        assertEquals("dr_li", w2.getUsername());
        assertEquals(0L, w2.getPatientCount());
        assertEquals(0L, w2.getRecordCount());
        assertEquals(0.0, w2.getArchiveRate());
        assertNull(w2.getAvgQcScore());

        assertEquals(1, vo.getRecentFailLogs().size());
    }

    @Test
    void topQcIssuesSqlFiltersSupersededDeletedAndGroupsByFourColumns() throws NoSuchMethodException {
        Method method = AdminDashboardMapper.class.getMethod("selectTopQcIssues");
        Select select = method.getAnnotation(Select.class);
        String sql = String.join(" ", select.value());

        assertTrue(sql.contains("ar.status <> 'SUPERSEDED'"));
        assertTrue(sql.contains("mr.deleted = 0"));
        assertTrue(sql.contains("mr.status <> 'DRAFT'"));
        assertTrue(sql.contains("mr.latest_report_id = ar.id"));
        assertTrue(sql.contains("mr.current_version_id = ar.version_id"));
        assertTrue(sql.contains("GROUP BY qi.issue_source, qi.rule_code, qi.title, qi.severity"));
    }
}
