package com.medai.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.medai.common.aspect.OperationLogAspect;
import com.medai.common.context.LoginUser;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.dto.admin.req.TransferUserDataReq;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.admin.vo.AdminDashboardVO;
import com.medai.dto.admin.vo.TransferUserDataVO;
import com.medai.dto.admin.vo.UserOwnershipSummaryVO;
import com.medai.dto.log.OperationLogQueryReq;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysOperationLog;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.impl.AdminExportServiceImpl;
import com.medai.service.impl.AdminTransferServiceImpl;
import com.medai.service.impl.OperationLogServiceImpl;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * UT-10：医生数据批量交接与 Excel 导出（POI 回读校验）单元测试。
 */
class AdminTransferAndExportTest {

    private SysUserMapper userMapper;
    private PatientInfoMapper patientMapper;
    private MedicalRecordMapper recordMapper;
    private SysOperationLogMapper logMapper;
    private AdminTransferServiceImpl transferService;
    private AdminDashboardService dashboardService;
    private AdminExportServiceImpl exportService;
    private MockHttpServletRequest request;

    @BeforeAll
    static void initMybatisTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SysOperationLog.class);
    }

    @BeforeEach
    void setUp() {
        userMapper = mock(SysUserMapper.class);
        patientMapper = mock(PatientInfoMapper.class);
        recordMapper = mock(MedicalRecordMapper.class);
        logMapper = mock(SysOperationLogMapper.class);
        dashboardService = mock(AdminDashboardService.class);

        transferService = new AdminTransferServiceImpl(userMapper, patientMapper, recordMapper, logMapper);
        OperationLogServiceImpl logService = new OperationLogServiceImpl(logMapper);
        exportService = new AdminExportServiceImpl(logService, logMapper, dashboardService);

        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        request = new MockHttpServletRequest("POST", "/api/admin/users/2/transfer-data");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void ownershipSummaryValidatesRoleAndReturnsCounts() {
        when(userMapper.selectById(99L)).thenReturn(null);
        assertEquals(404, assertThrows(BusinessException.class,
                () -> transferService.getOwnershipSummary(99L)).getCode());

        when(userMapper.selectById(1L)).thenReturn(buildUser(1L, "管理员", "心内科", "ADMIN", 1));
        assertEquals(400, assertThrows(BusinessException.class,
                () -> transferService.getOwnershipSummary(1L)).getCode());

        SysUser doctor = buildUser(2L, "张明远", "心内科", "DOCTOR", 1);
        when(userMapper.selectById(2L)).thenReturn(doctor);
        when(patientMapper.countActiveByCreatorId(2L)).thenReturn(2L);
        when(recordMapper.countActiveByDoctorId(2L)).thenReturn(3L);
        when(patientMapper.countDeletedByCreatorId(2L)).thenReturn(1L);
        when(recordMapper.countDeletedByDoctorId(2L)).thenReturn(1L);
        when(recordMapper.countAnalyzingByDoctorId(2L)).thenReturn(0L);
        when(recordMapper.countOwnershipConflictsByDoctorId(2L)).thenReturn(0L);

        UserOwnershipSummaryVO summary = transferService.getOwnershipSummary(2L);
        assertEquals(2L, summary.getActivePatientCount());
        assertEquals(3L, summary.getActiveRecordCount());
        assertEquals(1L, summary.getDeletedPatientCount());
        assertEquals(1L, summary.getDeletedRecordCount());
    }

    @Test
    void transferRejectsSelfDisabledNonDoctorAndEmptyData() {
        // 自己交接自己 -> 400
        TransferUserDataReq selfReq = buildReq(2L, "调岗", 1, 1, false);
        assertEquals(400, assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, selfReq)).getCode());

        // 目标禁用 -> 400
        SysUser src = buildUser(2L, "张明远", "心内科", "DOCTOR", 1);
        SysUser disabledDst = buildUser(3L, "李静雅", "心内科", "DOCTOR", 0);
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(src, disabledDst));
        TransferUserDataReq req = buildReq(3L, "调岗", 1, 1, false);
        assertEquals(400, assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, req)).getCode());

        // 非医生角色 -> 400
        SysUser adminUser = buildUser(1L, "管理员", "信息科", "ADMIN", 1);
        when(userMapper.selectListByIdsForUpdate(List.of(1L, 2L))).thenReturn(List.of(adminUser, src));
        assertEquals(400, assertThrows(BusinessException.class,
                () -> transferService.transferData(1L, buildReq(2L, "调岗", 1, 1, false))).getCode());

        // 预览与实际均为空 -> 400
        SysUser enabledDst = buildUser(3L, "李静雅", "心内科", "DOCTOR", 1);
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(src, enabledDst));
        when(patientMapper.selectActiveIdsByCreatorId(2L)).thenReturn(List.of());
        when(recordMapper.selectActivePatientIdsByDoctorId(2L)).thenReturn(List.of());
        when(patientMapper.selectActiveByCreatorIdForUpdate(2L)).thenReturn(List.of());
        when(recordMapper.selectActiveForTransferLock(eq(2L), eq(List.of()))).thenReturn(List.of());

        assertEquals(400, assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, buildReq(3L, "离职", 0, 0, false))).getCode());

        // 实际已被清空但预览仍为 (2, 2) -> 必须返回 409 STALE_PREVIEW 而非 400
        BusinessException stale = assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, buildReq(3L, "离职", 2, 2, false)));
        assertEquals(409, stale.getCode());
        assertEquals("STALE_PREVIEW", ((AdminConflictVO) stale.getData()).getConflictType());
    }

    @Test
    void transferChecksCrossDepartmentConflictAnalyzingAndStalePreview() {
        SysUser src = buildUser(2L, "张明远", "心内科", "DOCTOR", 1);
        SysUser otherDeptDst = buildUser(3L, "李静雅", "呼吸内科", "DOCTOR", 1);
        PatientInfo p1 = buildPatient(10L, 2L, 0);
        MedicalRecord r1 = buildRecord(100L, 10L, 2L, "REVIEWED", 0);

        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(src, otherDeptDst));
        when(patientMapper.selectActiveIdsByCreatorId(2L)).thenReturn(List.of(10L));
        when(recordMapper.selectActivePatientIdsByDoctorId(2L)).thenReturn(List.of(10L));
        when(patientMapper.selectRawByIdsForUpdate(List.of(10L))).thenReturn(List.of(p1));
        when(patientMapper.selectActiveByCreatorIdForUpdate(2L)).thenReturn(List.of(p1));
        when(recordMapper.selectActiveForTransferLock(2L, List.of(10L))).thenReturn(List.of(r1));

        // 跨科室未确认 -> 409 CROSS_DEPARTMENT
        BusinessException cross = assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, buildReq(3L, "调岗", 1, 1, false)));
        assertEquals(409, cross.getCode());
        assertEquals("CROSS_DEPARTMENT", ((AdminConflictVO) cross.getData()).getConflictType());

        // 存在分析中病历 -> 409 ANALYZING
        MedicalRecord analyzing = buildRecord(100L, 10L, 2L, "ANALYZING", 0);
        when(recordMapper.selectActiveForTransferLock(2L, List.of(10L))).thenReturn(List.of(analyzing));
        BusinessException exAnalyzing = assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, buildReq(3L, "调岗", 1, 1, true)));
        assertEquals(409, exAnalyzing.getCode());
        AdminConflictVO analyzingVo = (AdminConflictVO) exAnalyzing.getData();
        assertEquals("ANALYZING", analyzingVo.getConflictType());
        assertEquals(1L, analyzingVo.getConflictCount());

        // 两类归属异常并集 -> 409 OWNERSHIP_CONFLICT
        MedicalRecord foreignPatientRecord = buildRecord(101L, 20L, 2L, "DRAFT", 0); // 类型 A：关联他人患者
        MedicalRecord foreignDoctorRecord = buildRecord(102L, 10L, 4L, "DRAFT", 0);  // 类型 B：本患者有他人病历
        when(recordMapper.selectActiveForTransferLock(2L, List.of(10L)))
                .thenReturn(List.of(r1, foreignPatientRecord, foreignDoctorRecord));
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> transferService.transferData(2L, buildReq(3L, "调岗", 1, 2, true)));
        assertEquals(409, conflict.getCode());
        AdminConflictVO conflictVo = (AdminConflictVO) conflict.getData();
        assertEquals("OWNERSHIP_CONFLICT", conflictVo.getConflictType());
        assertEquals(2L, conflictVo.getConflictCount());
    }

    @Test
    void transferSuccessFollowsLockOrderWritesSummaryLogAndRollsBackOnCountMismatch() {
        SysUser src = buildUser(2L, "张明远", "心内科", "DOCTOR", 1);
        SysUser dst = buildUser(3L, "李静雅", "心内科", "DOCTOR", 1);
        PatientInfo p1 = buildPatient(10L, 2L, 0);
        PatientInfo p2 = buildPatient(11L, 2L, 0);
        MedicalRecord r1 = buildRecord(100L, 10L, 2L, "PENDING_REVIEW", 0);
        MedicalRecord r2 = buildRecord(101L, 11L, 2L, "REVIEWED", 0);

        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L))).thenReturn(List.of(src, dst));
        when(patientMapper.selectActiveIdsByCreatorId(2L)).thenReturn(List.of(10L, 11L));
        when(recordMapper.selectActivePatientIdsByDoctorId(2L)).thenReturn(List.of(10L, 11L));
        when(patientMapper.selectRawByIdsForUpdate(List.of(10L, 11L))).thenReturn(List.of(p1, p2));
        when(patientMapper.selectActiveByCreatorIdForUpdate(2L)).thenReturn(List.of(p1, p2));
        when(recordMapper.selectActiveForTransferLock(2L, List.of(10L, 11L))).thenReturn(List.of(r1, r2));
        when(patientMapper.transferActiveOwner(List.of(10L, 11L), 2L, 3L)).thenReturn(2);
        when(recordMapper.transferActiveOwner(List.of(100L, 101L), 2L, 3L)).thenReturn(2);
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        TransferUserDataVO result = transferService.transferData(2L, buildReq(3L, "调岗", 2, 2, false));
        assertEquals(2L, result.getSourceUserId());
        assertEquals(3L, result.getTargetUserId());
        assertEquals(2, result.getTransferredPatientCount());
        assertEquals(2, result.getTransferredRecordCount());
        assertEquals(Boolean.TRUE, request.getAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR));

        InOrder order = inOrder(userMapper, patientMapper, recordMapper, logMapper);
        order.verify(userMapper).selectListByIdsForUpdate(List.of(2L, 3L));
        order.verify(patientMapper).selectRawByIdsForUpdate(List.of(10L, 11L));
        order.verify(recordMapper).selectActiveForTransferLock(2L, List.of(10L, 11L));
        order.verify(patientMapper).transferActiveOwner(List.of(10L, 11L), 2L, 3L);
        order.verify(recordMapper).transferActiveOwner(List.of(100L, 101L), 2L, 3L);

        ArgumentCaptor<SysOperationLog> logCaptor = ArgumentCaptor.forClass(SysOperationLog.class);
        order.verify(logMapper).insert(logCaptor.capture());
        assertEquals("用户管理", logCaptor.getValue().getModule());
        assertEquals("交接 S=2 T=3 P=2 R=2 C=调岗", logCaptor.getValue().getAction());
        assertEquals("SUCCESS", logCaptor.getValue().getStatus());

        // 第二次更新行数不符 -> 抛 409 回滚且不写入成功摘要
        request.removeAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR);
        SysOperationLogMapper freshLogMapper = mock(SysOperationLogMapper.class);
        AdminTransferServiceImpl rollbackSvc =
                new AdminTransferServiceImpl(userMapper, patientMapper, recordMapper, freshLogMapper);
        when(recordMapper.transferActiveOwner(List.of(100L, 101L), 2L, 3L)).thenReturn(1);
        assertEquals(409, assertThrows(BusinessException.class,
                () -> rollbackSvc.transferData(2L, buildReq(3L, "调岗", 2, 2, false))).getCode());
        verify(freshLogMapper, never()).insert(any(SysOperationLog.class));
        assertNull(request.getAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR));
    }

    @Test
    void exportOperationLogsCanBeReadBackWithHeadersAndEmptyTemplate() throws IOException {
        SysOperationLog log1 = new SysOperationLog();
        log1.setRequestId("req-001");
        log1.setUsername("dr_zhang");
        log1.setModule("病历复核");
        log1.setAction("=SUM(1,1) 提交复核归档");
        log1.setHttpMethod("POST");
        log1.setRequestUri("/api/reports/3001/review");
        log1.setRequestIp("127.0.0.1");
        log1.setStatus("FAIL");
        log1.setCostMs(25);
        log1.setErrorMsg("=SUM(1,1) 存在未处置高危缺陷");
        log1.setCreatedAt(LocalDateTime.of(2026, 12, 27, 14, 20, 10));

        when(logMapper.selectList(any())).thenReturn(List.of(log1));
        AdminExportService.ExportFile file = exportService.exportOperationLogs(new OperationLogQueryReq());
        assertTrue(file.fileName().matches("^operation-logs-\\d{8}-\\d{6}\\.xlsx$"));

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file.content()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals("操作与异常日志", sheet.getSheetName());
            assertEquals("序号", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("RequestId", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("记录时间", sheet.getRow(0).getCell(11).getStringCellValue());
            assertEquals(1, sheet.getLastRowNum());
            assertEquals("req-001", sheet.getRow(1).getCell(1).getStringCellValue());
            // 公式前缀文本在普通列按字符串安全写入，不按公式求值
            assertEquals(CellType.STRING, sheet.getRow(1).getCell(4).getCellType());
            assertEquals("=SUM(1,1) 提交复核归档", sheet.getRow(1).getCell(4).getStringCellValue());
            // 异常摘要列执行严格白名单过滤，混入公式/自由文本的未知错误必须脱敏
            assertEquals(CellType.STRING, sheet.getRow(1).getCell(10).getCellType());
            assertEquals("异常详情已脱敏 (requestId=req-001)", sheet.getRow(1).getCell(10).getStringCellValue());
            assertEquals("2026-12-27 14:20:10", sheet.getRow(1).getCell(11).getStringCellValue());
        }

        // 空数据必须保留表头
        when(logMapper.selectList(any())).thenReturn(List.of());
        AdminExportService.ExportFile emptyFile = exportService.exportOperationLogs(new OperationLogQueryReq());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(emptyFile.content()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertEquals(0, sheet.getLastRowNum());
            assertEquals("异常摘要", sheet.getRow(0).getCell(10).getStringCellValue());
        }
    }

    @Test
    void exportQcSummaryContainsFourSheetsAndValidData() throws IOException {
        AdminDashboardVO dashboard = new AdminDashboardVO();
        dashboard.getSystemOverview().setTotalUsers(3);
        dashboard.getSystemOverview().setTotalRecords(4);
        dashboard.getSystemOverview().setArchiveRate(25.0);
        dashboard.getSystemOverview().setAvgQcScore(82.5);
        dashboard.getAiOverview().setMockEnabled(true);
        dashboard.getAiOverview().setEffectiveModelName("deepseek-chat");
        dashboard.getAiOverview().setModelSourceLabel("Prompt 模板");
        dashboard.getAiOverview().setAvgDurationMs(null);
        dashboard.getAiOverview().setRecent7dFailRate(12.5);

        dashboard.setDepartmentQcStats(List.of(
                new AdminDashboardVO.DepartmentQcStatItem("心内科", 3, 2, 1, 33.3, 1, 82.5),
                new AdminDashboardVO.DepartmentQcStatItem("呼吸内科", 1, 0, 0, 0.0, 0, null)
        ));

        AdminDashboardVO.DoctorWorkloadItem w1 = new AdminDashboardVO.DoctorWorkloadItem();
        w1.setUsername("dr_zhang");
        w1.setRealName("张明远");
        w1.setDepartment("心内科");
        w1.setStatus(1);
        w1.setPatientCount(2);
        w1.setRecordCount(3);
        w1.setReviewedCount(1);
        w1.setArchiveRate(33.3);
        w1.setAvgQcScore(82.5);
        dashboard.setDoctorWorkload(List.of(w1));

        dashboard.setTopQcIssues(List.of(
                new AdminDashboardVO.TopQcIssueItem("QC_ALLERGY", "过敏史冲突", "RULE", "HIGH", 4, 1)
        ));

        when(dashboardService.getDashboard()).thenReturn(dashboard);
        AdminExportService.ExportFile file = exportService.exportQcSummary();
        assertTrue(file.fileName().matches("^qc-admin-summary-\\d{8}-\\d{6}\\.xlsx$"));

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file.content()))) {
            assertEquals(4, wb.getNumberOfSheets());
            assertEquals("全院运行概览", wb.getSheetName(0));
            assertEquals("各科室质控统计", wb.getSheetName(1));
            assertEquals("医生在管工作量", wb.getSheetName(2));
            assertEquals("高频质控缺陷汇总", wb.getSheetName(3));

            Sheet deptSheet = wb.getSheet("各科室质控统计");
            assertEquals("心内科", deptSheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals(82.5, deptSheet.getRow(1).getCell(6).getNumericCellValue());
            assertEquals("-", deptSheet.getRow(2).getCell(6).getStringCellValue());

            Sheet docSheet = wb.getSheet("医生在管工作量");
            assertEquals("启用", docSheet.getRow(1).getCell(3).getStringCellValue());

            Sheet issueSheet = wb.getSheet("高频质控缺陷汇总");
            assertEquals("规则", issueSheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals(75.0, issueSheet.getRow(1).getCell(6).getNumericCellValue());
        }
    }

    private TransferUserDataReq buildReq(Long targetId, String reason,
                                         int expectedPatients, int expectedRecords,
                                         boolean confirmCrossDept) {
        TransferUserDataReq req = new TransferUserDataReq();
        req.setTargetUserId(targetId);
        req.setReason(reason);
        req.setExpectedPatientCount(expectedPatients);
        req.setExpectedRecordCount(expectedRecords);
        req.setConfirmCrossDepartment(confirmCrossDept);
        return req;
    }

    private SysUser buildUser(Long id, String realName, String dept, String role, Integer status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername("u" + id);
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

    private MedicalRecord buildRecord(Long id, Long patientId, Long doctorId, String status, Integer deleted) {
        MedicalRecord r = new MedicalRecord();
        r.setId(id);
        r.setPatientId(patientId);
        r.setDoctorId(doctorId);
        r.setStatus(status);
        r.setDeleted(deleted);
        return r;
    }
}
