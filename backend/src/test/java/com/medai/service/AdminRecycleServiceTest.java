package com.medai.service;

import com.medai.common.aspect.OperationLogAspect;
import com.medai.common.context.LoginUser;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.PageResult;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.admin.vo.DeletedPatientVO;
import com.medai.dto.admin.vo.RestoreResultVO;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysOperationLog;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.impl.AdminRecycleServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * UT-09：后台数据回收站分页脱敏与一致性恢复单元测试。
 */
class AdminRecycleServiceTest {

    private PatientInfoMapper patientMapper;
    private MedicalRecordMapper recordMapper;
    private SysUserMapper userMapper;
    private SysOperationLogMapper logMapper;
    private AdminRecycleServiceImpl service;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        patientMapper = mock(PatientInfoMapper.class);
        recordMapper = mock(MedicalRecordMapper.class);
        userMapper = mock(SysUserMapper.class);
        logMapper = mock(SysOperationLogMapper.class);
        service = new AdminRecycleServiceImpl(patientMapper, recordMapper, userMapper, logMapper);

        UserContext.set(new LoginUser(1L, "admin", "系统管理员", "信息科", "ADMIN"));
        request = new MockHttpServletRequest("POST", "/api/admin/recycle-bin/records/100/restore");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void pageDeletedPatientsMasksPrivacyFieldsAndClampsPageSize() {
        DeletedPatientVO row = new DeletedPatientVO();
        row.setId(10L);
        row.setPhone("13800138000");
        row.setIdCard("110101199001011234");
        row.setDeletedRecordCount(null);

        when(patientMapper.countDeleted("王")).thenReturn(1L);
        when(patientMapper.selectDeletedList("王", 0L, 100L)).thenReturn(List.of(row));

        PageResult<DeletedPatientVO> page = service.pageDeletedPatients(0L, 500L, " 王 ");
        assertEquals(1L, page.getTotal());
        assertEquals(1L, page.getPageNum());
        assertEquals(100L, page.getPageSize());
        assertEquals("138****8000", page.getList().get(0).getPhone());
        assertEquals("1101**********1234", page.getList().get(0).getIdCard());
        assertEquals(0L, page.getList().get(0).getDeletedRecordCount());
    }

    @Test
    void restorePatientSucceedsAndWarnsWhenOwnerDisabled() {
        PatientInfo deletedPatient = buildPatient(10L, 2L, 1);
        SysUser disabledDoctor = buildUser(2L, "张明远", "DOCTOR", 0);

        when(patientMapper.selectRawById(10L)).thenReturn(deletedPatient);
        when(userMapper.selectListByIdsForUpdate(anyCollection())).thenReturn(List.of(disabledDoctor));
        when(patientMapper.selectRawByIdForUpdate(10L)).thenReturn(deletedPatient);
        when(patientMapper.restoreById(10L)).thenReturn(1);

        RestoreResultVO result = service.restorePatient(10L);
        assertEquals(10L, result.getPatientId());
        assertNull(result.getRecordId());
        assertTrue(result.getPatientRestored());
        assertEquals(2L, result.getOwnerId());
        assertTrue(result.getOwnerDisabled());
        assertEquals("归属医生已停用，请前往用户管理交接", result.getWarning());

        InOrder order = inOrder(userMapper, patientMapper);
        order.verify(userMapper).selectListByIdsForUpdate(anyCollection());
        order.verify(patientMapper).selectRawByIdForUpdate(10L);
        order.verify(patientMapper).restoreById(10L);
    }

    @Test
    void restorePatientRejectsAlreadyRestoredAndMissing() {
        when(patientMapper.selectRawById(999L)).thenReturn(null);
        BusinessException notFound = assertThrows(BusinessException.class, () -> service.restorePatient(999L));
        assertEquals(404, notFound.getCode());

        PatientInfo activePatient = buildPatient(10L, 2L, 0);
        when(patientMapper.selectRawById(10L)).thenReturn(activePatient);
        when(userMapper.selectListByIdsForUpdate(anyCollection()))
                .thenReturn(List.of(buildUser(2L, "张明远", "DOCTOR", 1)));
        when(patientMapper.selectRawByIdForUpdate(10L)).thenReturn(activePatient);
        BusinessException conflict = assertThrows(BusinessException.class, () -> service.restorePatient(10L));
        assertEquals(409, conflict.getCode());
        assertEquals("ALREADY_RESTORED", ((AdminConflictVO) conflict.getData()).getConflictType());
    }

    @Test
    void restorePatientOwnedByPromotedDisabledAdminRequiresTargetDoctorThenReassigns() {
        PatientInfo deletedPatient = buildPatient(20L, 2L, 1);
        SysUser promotedDisabledAdmin = buildUser(2L, "张明远", "ADMIN", 0);
        SysUser activeDoctorB = buildUser(3L, "李静雅", "DOCTOR", 1);
        SysUser disabledDoctorC = buildUser(4L, "王医生", "DOCTOR", 0);

        when(patientMapper.selectRawById(20L)).thenReturn(deletedPatient);
        when(patientMapper.selectRawByIdForUpdate(20L)).thenReturn(deletedPatient);
        when(userMapper.selectListByIdsForUpdate(List.of(2L))).thenReturn(List.of(promotedDisabledAdmin));

        // 1. 未指定接管医生 -> 409 OWNER_ROLE_CHANGED
        BusinessException roleChanged = assertThrows(BusinessException.class,
                () -> service.restorePatient(20L, null));
        assertEquals(409, roleChanged.getCode());
        assertEquals("OWNER_ROLE_CHANGED", ((AdminConflictVO) roleChanged.getData()).getConflictType());

        // 2. 指定停用医生作为接管人 -> 409 OWNER_UNAVAILABLE
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 4L)))
                .thenReturn(List.of(promotedDisabledAdmin, disabledDoctorC));
        BusinessException unavailable = assertThrows(BusinessException.class,
                () -> service.restorePatient(20L, 4L));
        assertEquals(409, unavailable.getCode());
        assertEquals("OWNER_UNAVAILABLE", ((AdminConflictVO) unavailable.getData()).getConflictType());

        // 3. 指定启用医生 B -> 恢复并转交至 B，且同事务记录审计日志
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L)))
                .thenReturn(List.of(promotedDisabledAdmin, activeDoctorB));
        when(patientMapper.restoreByIdWithOwner(20L, 2L, 3L)).thenReturn(1);
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        RestoreResultVO res = service.restorePatient(20L, 3L);
        assertEquals(20L, res.getPatientId());
        assertTrue(res.getPatientRestored());
        assertEquals(3L, res.getOwnerId());
        assertFalse(res.getOwnerDisabled());
        assertEquals(Boolean.TRUE, request.getAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR));
        verify(patientMapper).restoreByIdWithOwner(20L, 2L, 3L);
    }

    @Test
    void restoreRecordWithDeletedPatientOwnedByPromotedAdminRestoresBothToTargetDoctor() {
        MedicalRecord deletedRecord = buildRecord(200L, 20L, 2L, "REVIEWED", 1);
        PatientInfo deletedPatient = buildPatient(20L, 2L, 1);
        SysUser promotedDisabledAdmin = buildUser(2L, "张明远", "ADMIN", 0);
        SysUser activeDoctorB = buildUser(3L, "李静雅", "DOCTOR", 1);

        when(recordMapper.selectRawById(200L)).thenReturn(deletedRecord);
        when(patientMapper.selectRawById(20L)).thenReturn(deletedPatient);
        when(patientMapper.selectRawByIdForUpdate(20L)).thenReturn(deletedPatient);
        when(recordMapper.selectRawByIdForUpdate(200L)).thenReturn(deletedRecord);
        when(userMapper.selectListByIdsForUpdate(List.of(2L))).thenReturn(List.of(promotedDisabledAdmin));

        // 1. 未确认联带恢复 -> 409 PATIENT_DELETED
        BusinessException needPatient = assertThrows(BusinessException.class,
                () -> service.restoreRecord(200L, false, null));
        assertEquals(409, needPatient.getCode());
        assertEquals("PATIENT_DELETED", ((AdminConflictVO) needPatient.getData()).getConflictType());

        // 2. 同意联带恢复但未指定接管医生 -> 409 OWNER_ROLE_CHANGED
        BusinessException needDoctor = assertThrows(BusinessException.class,
                () -> service.restoreRecord(200L, true, null));
        assertEquals(409, needDoctor.getCode());
        assertEquals("OWNER_ROLE_CHANGED", ((AdminConflictVO) needDoctor.getData()).getConflictType());

        // 3. 指定启用医生 B -> 同事务双恢复并转交至 B
        when(userMapper.selectListByIdsForUpdate(List.of(2L, 3L)))
                .thenReturn(List.of(promotedDisabledAdmin, activeDoctorB));
        when(patientMapper.restoreByIdWithOwner(20L, 2L, 3L)).thenReturn(1);
        when(recordMapper.restoreByIdWithOwner(200L, 2L, 3L)).thenReturn(1);
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        RestoreResultVO restored = service.restoreRecord(200L, true, 3L);
        assertEquals(20L, restored.getPatientId());
        assertEquals(200L, restored.getRecordId());
        assertTrue(restored.getPatientRestored());
        assertEquals(3L, restored.getOwnerId());
        assertFalse(restored.getOwnerDisabled());
        verify(patientMapper).restoreByIdWithOwner(20L, 2L, 3L);
        verify(recordMapper).restoreByIdWithOwner(200L, 2L, 3L);
    }

    @Test
    void restoreRecordWithDeletedPatientRequiresConfirmationThenRestoresBoth() {
        MedicalRecord record = buildRecord(100L, 10L, 2L, "PENDING_REVIEW", 1);
        PatientInfo deletedPatient = buildPatient(10L, 2L, 1);
        SysUser owner = buildUser(2L, "张明远", "DOCTOR", 1);

        when(recordMapper.selectRawById(100L)).thenReturn(record);
        when(patientMapper.selectRawById(10L)).thenReturn(deletedPatient);
        when(userMapper.selectListByIdsForUpdate(anyCollection())).thenReturn(List.of(owner));
        when(patientMapper.selectRawByIdForUpdate(10L)).thenReturn(deletedPatient);
        when(recordMapper.selectRawByIdForUpdate(100L)).thenReturn(record);

        // 未确认联带恢复患者 -> 409 PATIENT_DELETED 且无任何写库
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.restoreRecord(100L, false, null));
        assertEquals(409, ex.getCode());
        assertEquals("PATIENT_DELETED", ((AdminConflictVO) ex.getData()).getConflictType());
        verify(patientMapper, never()).restoreById(any());
        verify(recordMapper, never()).restoreById(any(), any());

        // 确认联带恢复 -> 按先患者后病历顺序双恢复
        when(patientMapper.restoreById(10L)).thenReturn(1);
        when(recordMapper.restoreById(100L, 2L)).thenReturn(1);

        RestoreResultVO result = service.restoreRecord(100L, true, null);
        assertTrue(result.getPatientRestored());
        assertEquals(10L, result.getPatientId());
        assertEquals(100L, result.getRecordId());
        assertFalse(result.getOwnerDisabled());
        assertNull(result.getWarning());

        InOrder order = inOrder(userMapper, patientMapper, recordMapper);
        order.verify(userMapper).selectListByIdsForUpdate(anyCollection());
        order.verify(patientMapper).selectRawByIdForUpdate(10L);
        order.verify(recordMapper).selectRawByIdForUpdate(100L);
        order.verify(patientMapper).restoreById(10L);
        order.verify(recordMapper).restoreById(100L, 2L);
    }

    @Test
    void restoreRecordHandlesOwnerMismatchTransferStaleAndUnavailable() {
        MedicalRecord record = buildRecord(101L, 11L, 2L, "REVIEWED", 1);
        PatientInfo patientOwnedByB = buildPatient(11L, 3L, 0);
        SysUser doctorA = buildUser(2L, "张明远", "DOCTOR", 1);
        SysUser doctorB = buildUser(3L, "李静雅", "DOCTOR", 1);

        when(recordMapper.selectRawById(101L)).thenReturn(record);
        when(patientMapper.selectRawById(11L)).thenReturn(patientOwnedByB);
        when(userMapper.selectListByIdsForUpdate(anyCollection())).thenReturn(List.of(doctorA, doctorB));
        when(patientMapper.selectRawByIdForUpdate(11L)).thenReturn(patientOwnedByB);
        when(recordMapper.selectRawByIdForUpdate(101L)).thenReturn(record);

        // 1. 未确认医生 -> 409 OWNER_MISMATCH
        BusinessException mismatch = assertThrows(BusinessException.class,
                () -> service.restoreRecord(101L, false, null));
        assertEquals(409, mismatch.getCode());
        AdminConflictVO vo = assertInstanceOf(AdminConflictVO.class, mismatch.getData());
        assertEquals("OWNER_MISMATCH", vo.getConflictType());
        assertEquals(3L, vo.getCurrentOwnerId());
        assertEquals("李静雅", vo.getCurrentOwnerName());

        // 2. 确认过期医生 C(4L) -> 409 STALE_OWNER
        BusinessException stale = assertThrows(BusinessException.class,
                () -> service.restoreRecord(101L, false, 4L));
        assertEquals(409, stale.getCode());
        assertEquals("STALE_OWNER", ((AdminConflictVO) stale.getData()).getConflictType());

        // 3. 确认 B(3L) 且 B 启用 -> 转交并写入同事务审计摘要，跳过通用成功日志
        when(recordMapper.restoreByIdWithOwner(101L, 2L, 3L)).thenReturn(1);
        when(logMapper.insert(any(SysOperationLog.class))).thenReturn(1);

        RestoreResultVO restored = service.restoreRecord(101L, false, 3L);
        assertEquals(3L, restored.getOwnerId());
        assertFalse(restored.getPatientRestored());
        assertFalse(restored.getOwnerDisabled());
        assertEquals(Boolean.TRUE, request.getAttribute(OperationLogAspect.SKIP_SUCCESS_LOG_ATTR));

        ArgumentCaptor<SysOperationLog> captor = ArgumentCaptor.forClass(SysOperationLog.class);
        verify(logMapper).insert(captor.capture());
        assertEquals("数据回收站", captor.getValue().getModule());
        assertTrue(captor.getValue().getAction().contains("101"));
        assertTrue(captor.getValue().getAction().contains("2"));
        assertTrue(captor.getValue().getAction().contains("3"));
        assertTrue(captor.getValue().getAction().length() <= 100);

        // 4. 患者当前归属医生停用 -> 409 OWNER_UNAVAILABLE
        SysUser disabledB = buildUser(3L, "李静雅", "DOCTOR", 0);
        when(userMapper.selectListByIdsForUpdate(anyCollection())).thenReturn(List.of(doctorA, disabledB));
        BusinessException unavailable = assertThrows(BusinessException.class,
                () -> service.restoreRecord(101L, false, 3L));
        assertEquals(409, unavailable.getCode());
        assertEquals("OWNER_UNAVAILABLE", ((AdminConflictVO) unavailable.getData()).getConflictType());
    }

    @Test
    void restoreRecordRejectsAnalyzingAlreadyRestoredAndInvalidConfirmedDoctor() {
        BusinessException badParam = assertThrows(BusinessException.class,
                () -> service.restoreRecord(102L, false, 0L));
        assertEquals(400, badParam.getCode());

        MedicalRecord analyzing = buildRecord(102L, 12L, 2L, "ANALYZING", 1);
        PatientInfo patient = buildPatient(12L, 2L, 0);
        when(recordMapper.selectRawById(102L)).thenReturn(analyzing);
        when(patientMapper.selectRawById(12L)).thenReturn(patient);
        when(userMapper.selectListByIdsForUpdate(anyCollection())).thenReturn(List.of(buildUser(2L, "张明远", "DOCTOR", 1)));
        when(patientMapper.selectRawByIdForUpdate(12L)).thenReturn(patient);
        when(recordMapper.selectRawByIdForUpdate(102L)).thenReturn(analyzing);

        BusinessException exAnalyzing = assertThrows(BusinessException.class,
                () -> service.restoreRecord(102L, false, null));
        assertEquals(409, exAnalyzing.getCode());
        assertEquals("ANALYSIS_UNRESOLVED", ((AdminConflictVO) exAnalyzing.getData()).getConflictType());

        MedicalRecord active = buildRecord(103L, 12L, 2L, "PENDING_REVIEW", 0);
        when(recordMapper.selectRawById(103L)).thenReturn(active);
        when(recordMapper.selectRawByIdForUpdate(103L)).thenReturn(active);
        BusinessException exAlready = assertThrows(BusinessException.class,
                () -> service.restoreRecord(103L, false, null));
        assertEquals(409, exAlready.getCode());
        assertEquals("ALREADY_RESTORED", ((AdminConflictVO) exAlready.getData()).getConflictType());
    }

    @Test
    void restoreRecordReturnsWarningWhenConsistentOwnerDisabled() {
        MedicalRecord record = buildRecord(104L, 14L, 2L, "DRAFT", 1);
        PatientInfo patient = buildPatient(14L, 2L, 0);
        SysUser disabledOwner = buildUser(2L, "张明远", "DOCTOR", 0);

        when(recordMapper.selectRawById(104L)).thenReturn(record);
        when(patientMapper.selectRawById(14L)).thenReturn(patient);
        when(userMapper.selectListByIdsForUpdate(anyCollection())).thenReturn(List.of(disabledOwner));
        when(patientMapper.selectRawByIdForUpdate(14L)).thenReturn(patient);
        when(recordMapper.selectRawByIdForUpdate(104L)).thenReturn(record);
        when(recordMapper.restoreById(104L, 2L)).thenReturn(1);

        RestoreResultVO vo = service.restoreRecord(104L, false, null);
        assertTrue(vo.getOwnerDisabled());
        assertNotNull(vo.getWarning());
        assertEquals("归属医生已停用，请前往用户管理交接", vo.getWarning());
    }

    private SysUser buildUser(Long id, String realName, String role, Integer status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername("u" + id);
        u.setRealName(realName);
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
