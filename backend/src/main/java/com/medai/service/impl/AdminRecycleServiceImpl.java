package com.medai.service.impl;

import com.medai.common.aspect.OperationLogAspect;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.PageResult;
import com.medai.common.util.DesensitizeUtil;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.admin.vo.DeletedPatientVO;
import com.medai.dto.admin.vo.DeletedRecordVO;
import com.medai.dto.admin.vo.RestoreResultVO;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysOperationLog;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.AdminRecycleService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * 后台数据回收站服务实现（严格遵循 docs/16 §3.2.2 与 §4.2）。
 *
 * <p>恢复病历严格按照全局锁序「用户（升序）→ 患者 → 病历」加排他锁，杜绝与医生数据交接发生死锁；
 * 所有条件更新必须恰好影响 1 行，否则回滚整笔事务。</p>
 */
@Service
public class AdminRecycleServiceImpl implements AdminRecycleService {

    static final String OWNER_DISABLED_WARNING = "归属医生已停用，请前往用户管理交接";
    private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ACTION_LEN = 100;
    private static final int MAX_URI_LEN = 255;

    private final PatientInfoMapper patientInfoMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final SysUserMapper sysUserMapper;
    private final SysOperationLogMapper sysOperationLogMapper;

    /**
     * 构造数据回收站服务。
     */
    public AdminRecycleServiceImpl(PatientInfoMapper patientInfoMapper,
                                   MedicalRecordMapper medicalRecordMapper,
                                   SysUserMapper sysUserMapper,
                                   SysOperationLogMapper sysOperationLogMapper) {
        this.patientInfoMapper = patientInfoMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.sysUserMapper = sysUserMapper;
        this.sysOperationLogMapper = sysOperationLogMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PageResult<DeletedPatientVO> pageDeletedPatients(Long pageNum, Long pageSize, String keyword) {
        long pNum = normalizePageNum(pageNum);
        long pSize = normalizePageSize(pageSize);
        String kw = normalizeKeyword(keyword);
        long offset = (pNum - 1) * pSize;

        long total = patientInfoMapper.countDeleted(kw);
        if (total <= 0) {
            return PageResult.of(List.of(), 0L, pNum, pSize);
        }
        List<DeletedPatientVO> list = patientInfoMapper.selectDeletedList(kw, offset, pSize);
        if (list == null) {
            list = new ArrayList<>();
        }
        for (DeletedPatientVO item : list) {
            // 回收站列表默认脱敏手机号与身份证号，防止明文隐私外泄
            item.setPhone(DesensitizeUtil.maskPhone(item.getPhone()));
            item.setIdCard(DesensitizeUtil.maskIdCard(item.getIdCard()));
            if (item.getDeletedRecordCount() == null) {
                item.setDeletedRecordCount(0L);
            }
        }
        return PageResult.of(list, total, pNum, pSize);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public RestoreResultVO restorePatient(Long id, Long targetDoctorId) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "患者 ID 必须为正整数");
        }
        if (targetDoctorId != null && targetDoctorId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "接管医生 ID 必须为正整数");
        }

        // 无锁预读定位原归属账号，严格按「sys_user(升序) → patient_info」加排他锁
        PatientInfo prePatient = patientInfoMapper.selectRawById(id);
        if (prePatient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        TreeSet<Long> userIdsToLock = new TreeSet<>();
        if (prePatient.getCreatorId() != null) {
            userIdsToLock.add(prePatient.getCreatorId());
        }
        if (targetDoctorId != null) {
            userIdsToLock.add(targetDoctorId);
        }

        Map<Long, SysUser> lockedUserMap = lockUsersInOrder(userIdsToLock);
        PatientInfo patient = patientInfoMapper.selectRawByIdForUpdate(id);
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        if (patient.getDeleted() == null || patient.getDeleted() == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该患者当前未处于删除状态",
                    AdminConflictVO.of("ALREADY_RESTORED"));
        }
        Long ownerId = patient.getCreatorId();
        if (ownerId != null && !lockedUserMap.containsKey(ownerId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "患者归属账号已变化，请刷新后重试",
                    AdminConflictVO.of("STALE_OWNER"));
        }

        SysUser owner = ownerId != null ? lockedUserMap.get(ownerId) : null;
        if (owner != null && "DOCTOR".equals(owner.getRole())) {
            // 原归属仍为医生角色：禁止在恢复时任意改派他人，保留既定归属与停用提醒流程
            if (targetDoctorId != null && !Objects.equals(targetDoctorId, ownerId)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "原归属账号仍为医生角色，禁止恢复时更改归属");
            }
            int rows = patientInfoMapper.restoreById(id);
            if (rows != 1) {
                throw new BusinessException(ErrorCode.CONFLICT, "该患者已被其他管理员恢复",
                        AdminConflictVO.of("ALREADY_RESTORED"));
            }
            boolean ownerDisabled = isUserDisabled(owner);
            String warning = ownerDisabled ? OWNER_DISABLED_WARNING : null;
            return new RestoreResultVO(patient.getId(), null, Boolean.TRUE,
                    ownerId, ownerDisabled, warning);
        }

        // F04：原归属账号已变更为管理员（非 DOCTOR）或不存在，必须由管理员指定一名启用医生接管后恢复
        if (targetDoctorId == null) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "原归属账号已变更为非医生角色，请指定一名启用医生接管后恢复",
                    AdminConflictVO.ofOwner("OWNER_ROLE_CHANGED", ownerId, owner != null ? owner.getRealName() : null));
        }
        SysUser targetDoctor = lockedUserMap.get(targetDoctorId);
        if (targetDoctor == null || !"DOCTOR".equals(targetDoctor.getRole()) || isUserDisabled(targetDoctor)) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "指定的接管医生不存在或未启用，请重新选择",
                    AdminConflictVO.of("OWNER_UNAVAILABLE"));
        }
        int rows = patientInfoMapper.restoreByIdWithOwner(patient.getId(), ownerId, targetDoctorId);
        if (rows != 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "该患者状态已变化，请刷新后重试",
                    AdminConflictVO.of("ALREADY_RESTORED"));
        }
        recordPatientOwnerTransferAuditLog(patient.getId(), ownerId, targetDoctorId);
        return new RestoreResultVO(patient.getId(), null, Boolean.TRUE,
                targetDoctorId, Boolean.FALSE, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PageResult<DeletedRecordVO> pageDeletedRecords(Long pageNum, Long pageSize, String keyword) {
        long pNum = normalizePageNum(pageNum);
        long pSize = normalizePageSize(pageSize);
        String kw = normalizeKeyword(keyword);
        long offset = (pNum - 1) * pSize;

        long total = medicalRecordMapper.countDeleted(kw);
        if (total <= 0) {
            return PageResult.of(List.of(), 0L, pNum, pSize);
        }
        List<DeletedRecordVO> list = medicalRecordMapper.selectDeletedList(kw, offset, pSize);
        if (list == null) {
            list = new ArrayList<>();
        }
        for (DeletedRecordVO item : list) {
            if (item.getPatientDeleted() == null) {
                item.setPatientDeleted(Boolean.FALSE);
            }
        }
        return PageResult.of(list, total, pNum, pSize);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public RestoreResultVO restoreRecord(Long id, boolean restorePatient, Long confirmedDoctorId) {
        if (id == null || id <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "病历 ID 必须为正整数");
        }
        if (confirmedDoctorId != null && confirmedDoctorId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "确认医生 ID 必须为正整数");
        }

        // 无锁预读定位关联患者与用户 ID，确保后续按「用户(升序) → 患者 → 病历」严格锁序加锁
        MedicalRecord preRecord = medicalRecordMapper.selectRawById(id);
        if (preRecord == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        Long prePatientId = preRecord.getPatientId();
        PatientInfo prePatient = prePatientId != null ? patientInfoMapper.selectRawById(prePatientId) : null;

        TreeSet<Long> userIdsToLock = new TreeSet<>();
        if (preRecord.getDoctorId() != null) {
            userIdsToLock.add(preRecord.getDoctorId());
        }
        if (prePatient != null && prePatient.getCreatorId() != null) {
            userIdsToLock.add(prePatient.getCreatorId());
        }
        if (confirmedDoctorId != null) {
            userIdsToLock.add(confirmedDoctorId);
        }

        // 1. 按升序锁定涉及用户
        Map<Long, SysUser> lockedUserMap = lockUsersInOrder(userIdsToLock);

        // 2. 锁定所属患者
        PatientInfo patient = prePatientId != null ? patientInfoMapper.selectRawByIdForUpdate(prePatientId) : null;
        // 3. 锁定目标病历
        MedicalRecord lockedRecord = medicalRecordMapper.selectRawByIdForUpdate(id);

        if (lockedRecord == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        if (!Objects.equals(lockedRecord.getPatientId(), prePatientId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历所属患者已变化，请刷新后重试",
                    AdminConflictVO.of("STALE_OWNER"));
        }
        if (lockedRecord.getDeleted() == null || lockedRecord.getDeleted() == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该病历当前未处于删除状态",
                    AdminConflictVO.of("ALREADY_RESTORED"));
        }
        if ("ANALYZING".equals(lockedRecord.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "该病历存在未结清的分析中状态，请在维护窗口确认旧任务结束后处理再恢复",
                    AdminConflictVO.of("ANALYSIS_UNRESOLVED"));
        }
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "所属患者不存在");
        }

        boolean patientDeleted = patient.getDeleted() != null && patient.getDeleted() == 1;
        if (patientDeleted && !restorePatient) {
            throw new BusinessException(ErrorCode.CONFLICT, "所属患者已删除，请确认是否联带恢复患者",
                    AdminConflictVO.of("PATIENT_DELETED"));
        }

        Long patientOwnerId = patient.getCreatorId();
        if (patientOwnerId != null && !lockedUserMap.containsKey(patientOwnerId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "患者当前归属医生已变化，请刷新后重新确认",
                    AdminConflictVO.of("STALE_OWNER"));
        }
        SysUser currentOwner = patientOwnerId != null ? lockedUserMap.get(patientOwnerId) : null;
        boolean ownerIsDoctor = currentOwner != null && "DOCTOR".equals(currentOwner.getRole());

        // F04：当所属患者当前归属账号已非医生角色（如原医生升为管理员后停用）
        if (!ownerIsDoctor) {
            if (!patientDeleted) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "患者当前归属为非医生账号，请先处理患者归属后再恢复",
                        AdminConflictVO.of("OWNER_UNAVAILABLE"));
            }
            // 患者与病历联带恢复：允许管理员直接指定启用医生接管两者，无需临时改回原账号角色
            if (confirmedDoctorId == null) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "原归属账号已变更为非医生角色，请指定一名启用医生接管后联带恢复",
                        AdminConflictVO.ofOwner("OWNER_ROLE_CHANGED", patientOwnerId,
                                currentOwner != null ? currentOwner.getRealName() : null));
            }
            SysUser targetDoctor = lockedUserMap.get(confirmedDoctorId);
            if (targetDoctor == null || !"DOCTOR".equals(targetDoctor.getRole()) || isUserDisabled(targetDoctor)) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "指定的接管医生不存在或未启用，请重新选择",
                        AdminConflictVO.of("OWNER_UNAVAILABLE"));
            }
            int pRows = patientInfoMapper.restoreByIdWithOwner(patient.getId(), patientOwnerId, confirmedDoctorId);
            if (pRows != 1) {
                throw new BusinessException(ErrorCode.CONFLICT, "患者状态已变化，请刷新后重试",
                        AdminConflictVO.of("ALREADY_RESTORED"));
            }
            int rRows = medicalRecordMapper.restoreByIdWithOwner(
                    lockedRecord.getId(), lockedRecord.getDoctorId(), confirmedDoctorId);
            if (rRows != 1) {
                throw new BusinessException(ErrorCode.CONFLICT, "病历状态已变化，请刷新后重试",
                        AdminConflictVO.of("ALREADY_RESTORED"));
            }
            recordOwnerTransferAuditLog(lockedRecord.getId(), lockedRecord.getDoctorId(), confirmedDoctorId, true);
            return new RestoreResultVO(patient.getId(), lockedRecord.getId(), Boolean.TRUE,
                    confirmedDoctorId, Boolean.FALSE, null);
        }

        boolean ownerMismatch = !Objects.equals(lockedRecord.getDoctorId(), patientOwnerId);

        if (ownerMismatch) {
            // 若预读与加锁期间患者归属发生变动，直接拒绝并要求管理员刷新重新确认
            if (prePatient == null || !Objects.equals(patientOwnerId, prePatient.getCreatorId())) {
                throw new BusinessException(ErrorCode.CONFLICT, "患者当前归属医生已变化，请刷新后重新确认",
                        AdminConflictVO.of("STALE_OWNER"));
            }
            if (confirmedDoctorId == null) {
                String currentOwnerName = currentOwner.getRealName();
                throw new BusinessException(ErrorCode.CONFLICT,
                        "该病历原主管医生与患者当前归属医生不一致，请确认随患者转交",
                        AdminConflictVO.ofOwner("OWNER_MISMATCH", patientOwnerId, currentOwnerName));
            }
            if (!Objects.equals(confirmedDoctorId, patientOwnerId)) {
                throw new BusinessException(ErrorCode.CONFLICT, "患者当前归属医生已变化，请刷新后重新确认",
                        AdminConflictVO.of("STALE_OWNER"));
            }
            if (isUserDisabled(currentOwner)) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "患者当前归属医生不可用，请先处理患者归属后再恢复",
                        AdminConflictVO.of("OWNER_UNAVAILABLE"));
            }

            boolean patientRestored = restorePatientIfNeeded(patient.getId(), patientDeleted && restorePatient);
            int rRows = medicalRecordMapper.restoreByIdWithOwner(
                    lockedRecord.getId(), lockedRecord.getDoctorId(), patientOwnerId);
            if (rRows != 1) {
                throw new BusinessException(ErrorCode.CONFLICT, "病历状态已变化，请刷新后重试",
                        AdminConflictVO.of("ALREADY_RESTORED"));
            }

            // 同事务记录归属变更恢复摘要日志，并标记切面跳过通用成功日志
            recordOwnerTransferAuditLog(lockedRecord.getId(), lockedRecord.getDoctorId(),
                    patientOwnerId, patientRestored);
            return new RestoreResultVO(patient.getId(), lockedRecord.getId(), patientRestored,
                    patientOwnerId, Boolean.FALSE, null);
        }

        // 归属一致场景：若携带了过期的 confirmedDoctorId 且与当前归属不同，拒绝旧确认
        if (confirmedDoctorId != null && !Objects.equals(confirmedDoctorId, patientOwnerId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "患者当前归属医生已变化，请刷新后重新确认",
                    AdminConflictVO.of("STALE_OWNER"));
        }

        boolean patientRestored = restorePatientIfNeeded(patient.getId(), patientDeleted && restorePatient);
        int rRows = medicalRecordMapper.restoreById(lockedRecord.getId(), lockedRecord.getDoctorId());
        if (rRows != 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历状态已变化，请刷新后重试",
                    AdminConflictVO.of("ALREADY_RESTORED"));
        }

        boolean ownerDisabled = isUserDisabled(currentOwner);
        String warning = ownerDisabled ? OWNER_DISABLED_WARNING : null;
        return new RestoreResultVO(patient.getId(), lockedRecord.getId(), patientRestored,
                lockedRecord.getDoctorId(), ownerDisabled, warning);
    }

    /** 按需恢复已删除患者，要求受影响行数恰好为 1，否则抛 409 回滚整笔事务。 */
    private boolean restorePatientIfNeeded(Long patientId, boolean shouldRestore) {
        if (!shouldRestore) {
            return false;
        }
        int pRows = patientInfoMapper.restoreById(patientId);
        if (pRows != 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "患者状态已变化，请刷新后重试",
                    AdminConflictVO.of("ALREADY_RESTORED"));
        }
        return true;
    }

    /** 按主键升序批量锁定涉及用户行，返回 id -> SysUser 映射。 */
    private Map<Long, SysUser> lockUsersInOrder(TreeSet<Long> userIdsToLock) {
        Map<Long, SysUser> lockedUserMap = new HashMap<>();
        if (userIdsToLock == null || userIdsToLock.isEmpty()) {
            return lockedUserMap;
        }
        List<SysUser> lockedUsers = sysUserMapper.selectListByIdsForUpdate(new ArrayList<>(userIdsToLock));
        if (lockedUsers != null) {
            for (SysUser u : lockedUsers) {
                if (u != null && u.getId() != null) {
                    lockedUserMap.put(u.getId(), u);
                }
            }
        }
        return lockedUserMap;
    }

    /** 在同一事务内写入患者归属转交恢复审计摘要日志。 */
    private void recordPatientOwnerTransferAuditLog(Long patientId, Long oldCreatorId, Long newCreatorId) {
        String action = String.format("恢复患者 P=%d 旧=%d 新=%d", patientId, oldCreatorId, newCreatorId);
        insertAuditLogInTx(action);
    }

    /** 在同一事务内写入病历归属转交恢复审计摘要日志。 */
    private void recordOwnerTransferAuditLog(Long recordId, Long oldDoctorId,
                                             Long newDoctorId, boolean patientRestored) {
        String action = String.format("恢复病历 R=%d 旧=%d 新=%d 联带=%s",
                recordId, oldDoctorId, newDoctorId, patientRestored ? "是" : "否");
        insertAuditLogInTx(action);
    }

    /** 在当前事务内落库回收站恢复摘要日志，并通知切面跳过通用成功日志。 */
    private void insertAuditLogInTx(String action) {
        if (action.length() > MAX_ACTION_LEN) {
            action = action.substring(0, MAX_ACTION_LEN);
        }
        SysOperationLog entity = new SysOperationLog();
        String requestId = MDC.get("requestId");
        HttpServletRequest request = currentRequest();
        entity.setRequestId(StringUtils.hasText(requestId) ? requestId : "-");
        entity.setUserId(UserContext.getUserId());
        entity.setUsername(UserContext.getUsername());
        entity.setModule("数据回收站");
        entity.setAction(action);
        entity.setHttpMethod(request != null ? truncate(request.getMethod(), 10) : "-");
        entity.setRequestUri(request != null ? truncate(request.getRequestURI(), MAX_URI_LEN) : "-");
        entity.setRequestIp(truncate(resolveClientIp(request), 64));
        entity.setStatus("SUCCESS");
        entity.setCostMs(0);
        entity.setErrorMsg(null);
        entity.setCreatedAt(LocalDateTime.now(BEIJING_ZONE));
        int inserted = sysOperationLogMapper.insert(entity);
        if (inserted != 1) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "写入回收站恢复审计日志失败");
        }
        OperationLogAspect.markSuccessLogRecorded();
    }

    private boolean isUserDisabled(SysUser user) {
        return user == null || user.getStatus() == null || user.getStatus() == 0;
    }

    private long normalizePageNum(Long pageNum) {
        return pageNum == null || pageNum < 1 ? 1L : pageNum;
    }

    private long normalizePageSize(Long pageSize) {
        return pageSize == null || pageSize < 1 ? 10L : Math.min(pageSize, 100L);
    }

    private String normalizeKeyword(String keyword) {
        return StringUtils.hasText(keyword) ? keyword.trim() : null;
    }

    private HttpServletRequest currentRequest() {
        try {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                return attrs.getRequest();
            }
        } catch (Exception ignored) {
            // 非 Web 线程调用时安全降级
        }
        return null;
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "-";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded) && !"unknown".equalsIgnoreCase(forwarded)) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp) && !"unknown".equalsIgnoreCase(realIp)) {
            return realIp.trim();
        }
        String remoteAddr = request.getRemoteAddr();
        return StringUtils.hasText(remoteAddr) ? remoteAddr : "-";
    }

    private String truncate(String text, int maxLen) {
        if (text == null) {
            return null;
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }
}
