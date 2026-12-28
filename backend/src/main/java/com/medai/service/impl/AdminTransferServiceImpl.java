package com.medai.service.impl;

import com.medai.common.aspect.OperationLogAspect;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.dto.admin.req.AssignPatientOwnerReq;
import com.medai.dto.admin.req.TransferUserDataReq;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.admin.vo.AssignPatientOwnerVO;
import com.medai.dto.admin.vo.PatientOwnershipSummaryVO;
import com.medai.dto.admin.vo.TransferUserDataVO;
import com.medai.dto.admin.vo.UserOwnershipSummaryVO;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysOperationLog;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.AdminTransferService;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * 医生在用数据批量交接服务实现（严格遵循 docs/16 §3.3 与 §4.3）。
 *
 * <p>严格按「用户（升序）→ 患者（升序）→ 病历（升序）」加排他锁，不篡改历史版本作者、报告复核人、
 * 质控处置人及个人 AI 问答归属；成功摘要与业务同事务写入操作日志表。</p>
 */
@Service
public class AdminTransferServiceImpl implements AdminTransferService {

    private static final Set<String> ALLOWED_REASONS = Set.of("离职", "调岗", "停用", "其他");
    private static final Set<String> ALLOWED_ASSIGN_REASONS = Set.of("历史归属纠正", "建档纠正", "其他");
    private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ACTION_LEN = 100;
    private static final int MAX_URI_LEN = 255;

    private final SysUserMapper sysUserMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final SysOperationLogMapper sysOperationLogMapper;

    /**
     * 构造医生数据交接服务。
     */
    public AdminTransferServiceImpl(SysUserMapper sysUserMapper,
                                    PatientInfoMapper patientInfoMapper,
                                    MedicalRecordMapper medicalRecordMapper,
                                    SysOperationLogMapper sysOperationLogMapper) {
        this.sysUserMapper = sysUserMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.sysOperationLogMapper = sysOperationLogMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public UserOwnershipSummaryVO getOwnershipSummary(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "用户 ID 必须为正整数");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (!"DOCTOR".equals(user.getRole())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "仅医生账号支持查看交接数据概览");
        }
        UserOwnershipSummaryVO vo = new UserOwnershipSummaryVO();
        vo.setUserId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setDepartment(user.getDepartment());
        vo.setStatus(user.getStatus());
        vo.setActivePatientCount(patientInfoMapper.countActiveByCreatorId(userId));
        vo.setActiveRecordCount(medicalRecordMapper.countActiveByDoctorId(userId));
        vo.setDeletedPatientCount(patientInfoMapper.countDeletedByCreatorId(userId));
        vo.setDeletedRecordCount(medicalRecordMapper.countDeletedByDoctorId(userId));
        vo.setAnalyzingRecordCount(medicalRecordMapper.countAnalyzingByDoctorId(userId));
        vo.setOwnershipConflictCount(medicalRecordMapper.countOwnershipConflictsByDoctorId(userId));
        return vo;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public TransferUserDataVO transferData(Long sourceUserId, TransferUserDataReq req) {
        validateBasicRequest(sourceUserId, req);
        Long targetUserId = req.getTargetUserId();
        String reason = req.getReason().trim();

        // 1. 按主键升序锁定源医生与目标医生
        List<Long> sortedUserIds = Stream.of(sourceUserId, targetUserId).distinct().sorted().toList();
        List<SysUser> lockedUsers = safeList(sysUserMapper.selectListByIdsForUpdate(sortedUserIds));
        SysUser source = findUser(lockedUsers, sourceUserId);
        SysUser target = findUser(lockedUsers, targetUserId);
        if (source == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "源医生账号不存在");
        }
        if (target == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "接收医生账号不存在");
        }
        if (!"DOCTOR".equals(source.getRole()) || !"DOCTOR".equals(target.getRole())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "交接双方必须均为医生角色（DOCTOR）");
        }
        if (target.getStatus() == null || target.getStatus() != 1) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "接收医生必须为启用状态");
        }

        // 2. 预读定位涉及患者范围并按主键升序加锁
        List<Long> prePatientIds = safeList(patientInfoMapper.selectActiveIdsByCreatorId(sourceUserId));
        List<Long> preRecordPatientIds = safeList(medicalRecordMapper.selectActivePatientIdsByDoctorId(sourceUserId));
        TreeSet<Long> lockPatientIdSet = new TreeSet<>();
        for (Long pid : prePatientIds) {
            if (pid != null) {
                lockPatientIdSet.add(pid);
            }
        }
        for (Long pid : preRecordPatientIds) {
            if (pid != null) {
                lockPatientIdSet.add(pid);
            }
        }
        List<Long> lockPatientIds = new ArrayList<>(lockPatientIdSet);

        Map<Long, PatientInfo> lockedPatientMap = new HashMap<>();
        if (!lockPatientIds.isEmpty()) {
            List<PatientInfo> rawLockedPatients = safeList(patientInfoMapper.selectRawByIdsForUpdate(lockPatientIds));
            for (PatientInfo p : rawLockedPatients) {
                if (p != null && p.getId() != null) {
                    lockedPatientMap.put(p.getId(), p);
                }
            }
        }

        // 复核源医生在用患者集合（已持有源用户行锁，可安全发现并拒绝并发新增/归属变化）
        List<PatientInfo> activePatientsAfterLock =
                safeList(patientInfoMapper.selectActiveByCreatorIdForUpdate(sourceUserId));
        TreeSet<Long> activePatientIds = new TreeSet<>();
        for (PatientInfo p : activePatientsAfterLock) {
            if (p == null || p.getId() == null) {
                continue;
            }
            if (!lockPatientIdSet.contains(p.getId())) {
                throw new BusinessException(ErrorCode.CONFLICT, "源医生名下患者在提交期间发生变化，请刷新预览后重试",
                        AdminConflictVO.ofCount("STALE_PREVIEW", null));
            }
            activePatientIds.add(p.getId());
            lockedPatientMap.putIfAbsent(p.getId(), p);
        }

        // 3. 按主键升序锁定全部关联在用病历
        List<MedicalRecord> lockedRecords =
                safeList(medicalRecordMapper.selectActiveForTransferLock(sourceUserId, lockPatientIds));

        // 4. 基于已锁定的行重算归属冲突、分析中状态、预览规模与跨科室确认
        List<MedicalRecord> sourceActiveRecords = new ArrayList<>();
        TreeSet<Long> conflictRecordIds = new TreeSet<>();
        long analyzingCount = 0;

        for (MedicalRecord record : lockedRecords) {
            if (record == null || (record.getDeleted() != null && record.getDeleted() == 1)) {
                continue;
            }
            boolean isSourceRecord = Objects.equals(record.getDoctorId(), sourceUserId);
            boolean isSourceActivePatient = record.getPatientId() != null
                    && activePatientIds.contains(record.getPatientId());

            if (isSourceRecord) {
                sourceActiveRecords.add(record);
                if ("ANALYZING".equals(record.getStatus())) {
                    analyzingCount++;
                }
                PatientInfo patient = record.getPatientId() != null
                        ? lockedPatientMap.get(record.getPatientId()) : null;
                // 类型 A：源医生负责的在用病历关联了不存在、已删除或他人名下患者
                if (patient == null
                        || (patient.getDeleted() != null && patient.getDeleted() == 1)
                        || !Objects.equals(patient.getCreatorId(), sourceUserId)) {
                    if (record.getId() != null) {
                        conflictRecordIds.add(record.getId());
                    }
                }
            } else if (isSourceActivePatient) {
                // 类型 B：源医生名下在用患者存在其他医生负责的在用病历
                if (record.getId() != null) {
                    conflictRecordIds.add(record.getId());
                }
            }
        }

        if (!conflictRecordIds.isEmpty()) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "存在 " + conflictRecordIds.size() + " 份归属异常冲突病历，请先核对处理后再交接",
                    AdminConflictVO.ofCount("OWNERSHIP_CONFLICT", (long) conflictRecordIds.size()));
        }
        if (analyzingCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "存在 " + analyzingCount + " 份分析中病历，请等待分析结束后再交接",
                    AdminConflictVO.ofCount("ANALYZING", analyzingCount));
        }

        // 先校验预览数量，再判断是否为空（防止旧预览在并发清空后误报 400）
        if (activePatientIds.size() != req.getExpectedPatientCount()
                || sourceActiveRecords.size() != req.getExpectedRecordCount()) {
            throw new BusinessException(ErrorCode.CONFLICT, "源医生名下在用数据数量已变化，请刷新预览后重新确认",
                    AdminConflictVO.ofCount("STALE_PREVIEW", null));
        }
        if (activePatientIds.isEmpty() && sourceActiveRecords.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该医生名下暂无可交接的在用患者或病历");
        }

        String srcDept = trimOrNull(source.getDepartment());
        String dstDept = trimOrNull(target.getDepartment());
        boolean crossDept = srcDept == null || dstDept == null || !srcDept.equals(dstDept);
        if (crossDept && !Boolean.TRUE.equals(req.getConfirmCrossDepartment())) {
            throw new BusinessException(ErrorCode.CONFLICT, "跨科室或科室信息缺失交接需要二次确认",
                    AdminConflictVO.of("CROSS_DEPARTMENT"));
        }

        // 5. 条件批量更新患者归属与病历主管医生，任一影响行数不匹配立即回滚
        int pRows = 0;
        if (!activePatientIds.isEmpty()) {
            pRows = patientInfoMapper.transferActiveOwner(
                    new ArrayList<>(activePatientIds), sourceUserId, targetUserId);
            if (pRows != activePatientIds.size()) {
                throw new BusinessException(ErrorCode.CONFLICT, "患者交接更新数量不匹配，事务已回滚",
                        AdminConflictVO.ofCount("STALE_PREVIEW", null));
            }
        }

        int rRows = 0;
        List<Long> sortedRecordIds = sourceActiveRecords.stream()
                .map(MedicalRecord::getId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
        if (!sortedRecordIds.isEmpty()) {
            rRows = medicalRecordMapper.transferActiveOwner(sortedRecordIds, sourceUserId, targetUserId);
            if (rRows != sortedRecordIds.size()) {
                throw new BusinessException(ErrorCode.CONFLICT, "病历交接更新数量不匹配，事务已回滚",
                        AdminConflictVO.ofCount("STALE_PREVIEW", null));
            }
        }

        // 6. 同事务写入固定格式批次摘要审计日志，并通知 AOP 切面跳过通用成功日志
        recordTransferSummaryLog(sourceUserId, targetUserId, pRows, rRows, reason);

        return new TransferUserDataVO(
                sourceUserId, source.getRealName(),
                targetUserId, target.getRealName(),
                pRows, rRows
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PatientOwnershipSummaryVO getPatientOwnershipSummary(Long patientId) {
        if (patientId == null || patientId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "患者 ID 必须为正整数");
        }
        PatientInfo patient = patientInfoMapper.selectRawById(patientId);
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        if (patient.getDeleted() != null && patient.getDeleted() == 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "该患者已删除，请前往数据回收站恢复并指定接管医生",
                    AdminConflictVO.of("PATIENT_DELETED"));
        }
        Long ownerId = patient.getCreatorId();
        SysUser owner = ownerId != null ? sysUserMapper.selectById(ownerId) : null;

        PatientOwnershipSummaryVO vo = new PatientOwnershipSummaryVO();
        vo.setPatientId(patient.getId());
        vo.setPatientNo(patient.getPatientNo());
        vo.setPatientName(patient.getName());
        vo.setCurrentOwnerId(ownerId);
        if (owner != null) {
            vo.setCurrentOwnerName(owner.getRealName());
            vo.setCurrentOwnerRole(owner.getRole());
            vo.setCurrentOwnerStatus(owner.getStatus());
        }
        vo.setActiveRecordCount(medicalRecordMapper.countActiveByPatientId(patientId));
        vo.setSameOwnerActiveRecordCount(ownerId != null
                ? medicalRecordMapper.countActiveByPatientIdAndDoctorId(patientId, ownerId) : 0L);
        vo.setOtherDoctorActiveRecordCount(ownerId != null
                ? medicalRecordMapper.countActiveByPatientIdAndOtherDoctor(patientId, ownerId) : vo.getActiveRecordCount());
        vo.setAnalyzingRecordCount(medicalRecordMapper.countAnalyzingByPatientId(patientId));
        vo.setDeletedRecordCount(medicalRecordMapper.countDeletedByPatientId(patientId));
        return vo;
    }

    /**
     * {@inheritDoc}
     *
     * <p>严格遵循全局锁序「sys_user(升序) → patient_info → medical_record(升序)」，
     * 仅允许纠正非医生账号名下的在用患者，并将同归属的在用病历一并原子转移至目标启用医生；
     * 不修改历史病历版本作者、报告复核人及个人问答归属。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AssignPatientOwnerVO assignPatientOwner(Long patientId, AssignPatientOwnerReq req) {
        if (patientId == null || patientId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "患者 ID 必须为正整数");
        }
        if (req == null || req.getTargetDoctorId() == null || req.getTargetDoctorId() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "接管医生 ID 必须为正整数");
        }
        if (req.getExpectedCurrentOwnerId() == null || req.getExpectedCurrentOwnerId() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原归属账号 ID 必须为正整数");
        }
        if (req.getExpectedActiveRecordCount() == null || req.getExpectedActiveRecordCount() < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "预览在用病历数量不能为负数");
        }
        if (!StringUtils.hasText(req.getReason()) || !ALLOWED_ASSIGN_REASONS.contains(req.getReason().trim())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "纠正原因仅允许：历史归属纠正、建档纠正、其他");
        }
        String reason = req.getReason().trim();
        Long targetDoctorId = req.getTargetDoctorId();

        // 无锁预读定位原归属账号 ID，确保后续 sys_user 行锁按主键升序获取
        PatientInfo prePatient = patientInfoMapper.selectRawById(patientId);
        if (prePatient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        TreeSet<Long> userIdsToLock = new TreeSet<>();
        if (prePatient.getCreatorId() != null) {
            userIdsToLock.add(prePatient.getCreatorId());
        }
        userIdsToLock.add(targetDoctorId);

        List<SysUser> lockedUsers = safeList(sysUserMapper.selectListByIdsForUpdate(new ArrayList<>(userIdsToLock)));
        Map<Long, SysUser> lockedUserMap = new HashMap<>();
        for (SysUser u : lockedUsers) {
            if (u != null && u.getId() != null) {
                lockedUserMap.put(u.getId(), u);
            }
        }

        // 2. 锁定患者原始行
        PatientInfo lockedPatient = patientInfoMapper.selectRawByIdForUpdate(patientId);
        if (lockedPatient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        if (lockedPatient.getDeleted() != null && lockedPatient.getDeleted() == 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "该患者已删除，请前往数据回收站恢复并指定接管医生",
                    AdminConflictVO.of("PATIENT_DELETED"));
        }
        Long oldOwnerId = lockedPatient.getCreatorId();
        if (oldOwnerId == null
                || !Objects.equals(oldOwnerId, req.getExpectedCurrentOwnerId())
                || !lockedUserMap.containsKey(oldOwnerId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "患者当前归属已变化，请刷新后重试",
                    AdminConflictVO.of("STALE_OWNER"));
        }
        SysUser oldOwner = lockedUserMap.get(oldOwnerId);
        if (oldOwner != null && "DOCTOR".equals(oldOwner.getRole())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "仅允许纠正非医生账号名下的在用患者归属，医生名下档案请通过用户管理数据交接处理",
                    AdminConflictVO.of("OWNER_IS_DOCTOR"));
        }
        SysUser targetDoctor = lockedUserMap.get(targetDoctorId);
        if (targetDoctor == null || !"DOCTOR".equals(targetDoctor.getRole())
                || targetDoctor.getStatus() == null || targetDoctor.getStatus() != 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "指定的接管医生不存在或未启用，请重新选择",
                    AdminConflictVO.of("OWNER_UNAVAILABLE"));
        }

        // 3. 按主键升序锁定该患者名下全部在用病历
        List<MedicalRecord> activeRecords = safeList(medicalRecordMapper.selectActiveByPatientIdForUpdate(patientId));
        List<Long> sameOwnerRecordIds = new ArrayList<>();
        long conflictCount = 0;
        long analyzingCount = 0;
        for (MedicalRecord record : activeRecords) {
            if (record == null || (record.getDeleted() != null && record.getDeleted() == 1)) {
                continue;
            }
            if ("ANALYZING".equals(record.getStatus())) {
                analyzingCount++;
            }
            if (Objects.equals(record.getDoctorId(), oldOwnerId)) {
                if (record.getId() != null) {
                    sameOwnerRecordIds.add(record.getId());
                }
            } else {
                conflictCount++;
            }
        }
        if (conflictCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "该患者存在 " + conflictCount + " 份非原归属负责的在用病历，请先核对处理后再纠正归属",
                    AdminConflictVO.ofCount("OWNERSHIP_CONFLICT", conflictCount));
        }
        if (analyzingCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "该患者存在 " + analyzingCount + " 份分析中病历，请等待分析结束后再纠正归属",
                    AdminConflictVO.ofCount("ANALYZING", analyzingCount));
        }
        if (sameOwnerRecordIds.size() != req.getExpectedActiveRecordCount()) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "该患者名下待同步纠正的在用病历数量已变化，请刷新后重试",
                    AdminConflictVO.ofCount("STALE_PREVIEW", (long) sameOwnerRecordIds.size()));
        }

        // 4. 条件更新患者归属与同归属在用病历，任一行数不匹配立即回滚
        int pRows = patientInfoMapper.transferActiveOwner(List.of(patientId), oldOwnerId, targetDoctorId);
        if (pRows != 1) {
            throw new BusinessException(ErrorCode.CONFLICT, "患者归属纠正更新数量不匹配，事务已回滚",
                    AdminConflictVO.of("STALE_OWNER"));
        }
        int rRows = 0;
        if (!sameOwnerRecordIds.isEmpty()) {
            sameOwnerRecordIds.sort(Long::compareTo);
            rRows = medicalRecordMapper.transferActiveOwner(sameOwnerRecordIds, oldOwnerId, targetDoctorId);
            if (rRows != sameOwnerRecordIds.size()) {
                throw new BusinessException(ErrorCode.CONFLICT, "病历归属纠正更新数量不匹配，事务已回滚",
                        AdminConflictVO.ofCount("STALE_PREVIEW", null));
            }
        }

        // 5. 同事务写入固定格式审计摘要日志
        recordAssignOwnerAuditLog(patientId, oldOwnerId, targetDoctorId, rRows, reason);

        return new AssignPatientOwnerVO(
                patientId,
                oldOwnerId,
                oldOwner != null ? oldOwner.getRealName() : null,
                targetDoctorId,
                targetDoctor.getRealName(),
                rRows,
                reason
        );
    }

    /** 校验交接基础请求参数合法性。 */
    private void validateBasicRequest(Long sourceUserId, TransferUserDataReq req) {
        if (sourceUserId == null || sourceUserId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "源医生 ID 必须为正整数");
        }
        if (req == null || req.getTargetUserId() == null || req.getTargetUserId() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "接收医生 ID 必须为正整数");
        }
        if (Objects.equals(sourceUserId, req.getTargetUserId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "源医生与接收医生不能为同一人");
        }
        if (!StringUtils.hasText(req.getReason()) || !ALLOWED_REASONS.contains(req.getReason().trim())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "交接原因仅允许：离职、调岗、停用、其他");
        }
        if (req.getExpectedPatientCount() == null || req.getExpectedPatientCount() < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "预览患者数量不能为负数");
        }
        if (req.getExpectedRecordCount() == null || req.getExpectedRecordCount() < 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "预览病历数量不能为负数");
        }
    }

    /** 严格按固定格式同事务写入归属纠正审计摘要日志（不含患者姓名等敏感文本）。 */
    private void recordAssignOwnerAuditLog(Long patientId, Long oldOwnerId,
                                           Long targetDoctorId, int recordRows, String reason) {
        String action = String.format("纠正归属 P=%d 旧=%d 新=%d R=%d C=%s",
                patientId, oldOwnerId, targetDoctorId, recordRows, reason);
        if (action.length() > MAX_ACTION_LEN) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "归属纠正审计摘要超出长度限制");
        }
        SysOperationLog entity = new SysOperationLog();
        String requestId = MDC.get("requestId");
        HttpServletRequest request = currentRequest();
        entity.setRequestId(StringUtils.hasText(requestId) ? requestId : "-");
        entity.setUserId(UserContext.getUserId());
        entity.setUsername(UserContext.getUsername());
        entity.setModule("患者管理");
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
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "写入归属纠正审计日志失败，事务已回滚");
        }
        OperationLogAspect.markSuccessLogRecorded();
    }

    /** 严格按 docs/16 §3.3.2 格式同事务写入交接摘要日志。 */
    private void recordTransferSummaryLog(Long sourceUserId, Long targetUserId,
                                          int patientRows, int recordRows, String reason) {
        String action = String.format("交接 S=%d T=%d P=%d R=%d C=%s",
                sourceUserId, targetUserId, patientRows, recordRows, reason);
        if (action.length() > MAX_ACTION_LEN) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "交接审计摘要超出长度限制");
        }
        SysOperationLog entity = new SysOperationLog();
        String requestId = MDC.get("requestId");
        HttpServletRequest request = currentRequest();
        entity.setRequestId(StringUtils.hasText(requestId) ? requestId : "-");
        entity.setUserId(UserContext.getUserId());
        entity.setUsername(UserContext.getUsername());
        entity.setModule("用户管理");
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
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "写入交接审计摘要日志失败，事务已回滚");
        }
        OperationLogAspect.markSuccessLogRecorded();
    }

    private SysUser findUser(List<SysUser> users, Long userId) {
        for (SysUser user : users) {
            if (user != null && Objects.equals(user.getId(), userId)) {
                return user;
            }
        }
        return null;
    }

    private <T> List<T> safeList(List<T> list) {
        return list != null ? list : List.of();
    }

    private String trimOrNull(String text) {
        return StringUtils.hasText(text) ? text.trim() : null;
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
