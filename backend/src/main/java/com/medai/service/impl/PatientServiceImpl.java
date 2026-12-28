package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.medai.common.aspect.OperationLogAspect;
import com.medai.common.constant.RoleEnum;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.PageResult;
import com.medai.common.util.DesensitizeUtil;
import com.medai.dto.admin.vo.AdminConflictVO;
import com.medai.dto.patient.CreatePatientReq;
import com.medai.dto.patient.PatientVO;
import com.medai.dto.patient.UpdatePatientReq;
import com.medai.dto.record.RecordListItemVO;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysOperationLog;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysOperationLogMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.PatientService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 患者档案业务实现类（成员 B）。
 *
 * <p>严格遵循数据归属隔离：非管理员仅能查看/操作 creator_id 等于本人的患者档案；列表与详情默认脱敏。</p>
 */
@Slf4j
@Service
public class PatientServiceImpl implements PatientService {

    /** 默认未知性别编码 */
    private static final String DEFAULT_GENDER = "UNKNOWN";
    /** 默认无明确过敏史文案 */
    private static final String DEFAULT_ALLERGY = "无明确过敏史";
    /** 日期序号前缀格式 */
    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;
    /** 并发建档触发患者编号唯一索引冲突时的最大新事务重试次数 */
    private static final int MAX_NO_CONFLICT_RETRIES = 6;
    private static final ZoneId BEIJING_ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ACTION_LEN = 100;
    private static final int MAX_URI_LEN = 255;

    private final PatientInfoMapper patientInfoMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final SysUserMapper sysUserMapper;
    private final SysOperationLogMapper sysOperationLogMapper;
    private final TransactionTemplate requiresNewTxTemplate;

    /**
     * 构造患者业务实现类（兼容单元测试无事务管理器与日志 Mapper 构造）。
     *
     * @param patientInfoMapper   患者 Mapper
     * @param medicalRecordMapper 病历 Mapper（用于病历数统计与删除保护）
     * @param sysUserMapper       用户 Mapper（用于组装建档医生姓名）
     */
    public PatientServiceImpl(PatientInfoMapper patientInfoMapper,
                              MedicalRecordMapper medicalRecordMapper,
                              SysUserMapper sysUserMapper) {
        this(patientInfoMapper, medicalRecordMapper, sysUserMapper, null, null);
    }

    /**
     * 构造患者业务实现类（兼容单元测试无日志 Mapper 构造）。
     */
    public PatientServiceImpl(PatientInfoMapper patientInfoMapper,
                              MedicalRecordMapper medicalRecordMapper,
                              SysUserMapper sysUserMapper,
                              @Nullable PlatformTransactionManager transactionManager) {
        this(patientInfoMapper, medicalRecordMapper, sysUserMapper, transactionManager, null);
    }

    /**
     * 构造患者业务实现类（注入事务管理器与日志 Mapper 以支持编号重试及管理员代建审计）。
     *
     * @param patientInfoMapper     患者 Mapper
     * @param medicalRecordMapper   病历 Mapper
     * @param sysUserMapper         用户 Mapper
     * @param transactionManager    Spring 事务管理器（可为 null）
     * @param sysOperationLogMapper 操作日志 Mapper（可为 null）
     */
    @Autowired
    public PatientServiceImpl(PatientInfoMapper patientInfoMapper,
                              MedicalRecordMapper medicalRecordMapper,
                              SysUserMapper sysUserMapper,
                              @Nullable PlatformTransactionManager transactionManager,
                              @Nullable SysOperationLogMapper sysOperationLogMapper) {
        this.patientInfoMapper = patientInfoMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.sysUserMapper = sysUserMapper;
        this.sysOperationLogMapper = sysOperationLogMapper;
        if (transactionManager != null) {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTxTemplate = tx;
        } else {
            this.requiresNewTxTemplate = null;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PageResult<PatientVO> pagePatients(Long pageNum, Long pageSize, String keyword) {
        long current = normalizePageNum(pageNum);
        long size = normalizePageSize(pageSize);

        LambdaQueryWrapper<PatientInfo> wrapper = Wrappers.lambdaQuery(PatientInfo.class);
        // 数据归属铁律：非管理员强制只能查看本人建档的患者
        if (!UserContext.isAdmin()) {
            wrapper.eq(PatientInfo::getCreatorId, UserContext.getUserId());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(PatientInfo::getName, kw)
                    .or().like(PatientInfo::getPatientNo, kw)
                    .or().like(PatientInfo::getPhone, kw));
        }
        wrapper.orderByDesc(PatientInfo::getId);

        Page<PatientInfo> page = patientInfoMapper.selectPage(new Page<>(current, size), wrapper);
        List<PatientInfo> records = page.getRecords();
        if (records == null || records.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), page.getCurrent(), page.getSize());
        }

        // 批量统计病历数与查询归属账号概要，避免 N+1 查询
        List<Long> patientIds = records.stream().map(PatientInfo::getId).toList();
        Map<Long, Long> recordCountMap = countRecordsByPatientIds(patientIds);
        Map<Long, SysUser> creatorMap = queryUserSummaries(
                records.stream().map(PatientInfo::getCreatorId).filter(Objects::nonNull).collect(Collectors.toSet()));

        List<PatientVO> voList = new ArrayList<>(records.size());
        for (PatientInfo patient : records) {
            voList.add(toPatientVO(patient,
                    recordCountMap.getOrDefault(patient.getId(), 0L),
                    creatorMap.get(patient.getCreatorId())));
        }
        return PageResult.of(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PatientVO getPatient(Long id) {
        PatientInfo patient = getAndCheckPatient(id);
        return buildPatientVO(patient);
    }

    /**
     * {@inheritDoc}
     *
     * <p>并发建档若命中患者编号唯一索引（uk_patient_no）冲突，通过 REQUIRES_NEW 新事务开启新快照重读已提交编号并有界重试，
     * 避免在同一 REPEATABLE READ 快照中重复撞号。</p>
     */
    @Override
    public PatientVO createPatient(CreatePatientReq req) {
        Set<String> attemptedNos = new HashSet<>();
        for (int attempt = 1; attempt <= MAX_NO_CONFLICT_RETRIES; attempt++) {
            try {
                if (requiresNewTxTemplate != null) {
                    return requiresNewTxTemplate.execute(status -> doCreatePatient(req, attemptedNos));
                }
                return doCreatePatient(req, attemptedNos);
            } catch (RuntimeException ex) {
                if (!isPatientNoDuplicateKey(ex)) {
                    throw ex;
                }
                log.debug("并发建档命中患者编号唯一键冲突，准备新事务重试: attempt={}/{}", attempt, MAX_NO_CONFLICT_RETRIES);
                if (attempt == MAX_NO_CONFLICT_RETRIES) {
                    throw new BusinessException(ErrorCode.CONFLICT, "系统繁忙，患者编号生成冲突，请稍后重试");
                }
            }
        }
        throw new BusinessException(ErrorCode.CONFLICT, "系统繁忙，患者编号生成冲突，请稍后重试");
    }

    /** 单次新事务内严格按「sys_user(升序) → patient_info」锁序完成归属核验、取号、患者插入与代建审计。 */
    private PatientVO doCreatePatient(CreatePatientReq req, Set<String> attemptedNos) {
        Long currentUserId = UserContext.getUserId();
        if (currentUserId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "登录已过期或未登录");
        }
        Long requestedCreatorId = req.getCreatorId();
        if (requestedCreatorId != null && requestedCreatorId <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "归属医生 ID 必须为正整数");
        }

        // 按主键升序锁定当前操作人与指定归属医生，避免与停用/改角色/交接互锁
        TreeSet<Long> userIdsToLock = new TreeSet<>();
        userIdsToLock.add(currentUserId);
        if (requestedCreatorId != null) {
            userIdsToLock.add(requestedCreatorId);
        }
        Map<Long, SysUser> lockedUserMap = lockUsersInOrder(userIdsToLock);
        SysUser dbUser = lockedUserMap.get(currentUserId);
        if (dbUser == null || !Integer.valueOf(1).equals(dbUser.getStatus())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在，请重新登录");
        }

        boolean operatorIsAdmin = RoleEnum.ADMIN.name().equals(dbUser.getRole());
        SysUser assignedOwner;
        if (operatorIsAdmin) {
            // R02：管理员新建患者时必须显式指定一名启用状态的医生，避免产生无法直接录病历的管理员归属档案
            if (requestedCreatorId == null) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "管理员新建患者时必须指定归属医生");
            }
            SysUser targetDoctor = lockedUserMap.get(requestedCreatorId);
            if (targetDoctor == null
                    || !RoleEnum.DOCTOR.name().equals(targetDoctor.getRole())
                    || !Integer.valueOf(1).equals(targetDoctor.getStatus())) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "指定的归属医生不存在或未启用，请重新选择",
                        AdminConflictVO.of("OWNER_UNAVAILABLE"));
            }
            assignedOwner = targetDoctor;
        } else {
            if (requestedCreatorId != null && !Objects.equals(requestedCreatorId, currentUserId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "医生账号不能为其他医生建档");
            }
            assignedOwner = dbUser;
        }

        String patientNo = generatePatientNo(attemptedNos);
        attemptedNos.add(patientNo);

        PatientInfo patient = new PatientInfo();
        patient.setPatientNo(patientNo);
        patient.setName(req.getName().trim());
        patient.setGender(StringUtils.hasText(req.getGender()) ? req.getGender() : DEFAULT_GENDER);
        patient.setAge(req.getAge() != null ? req.getAge() : 0);
        patient.setPhone(trimToNull(req.getPhone()));
        patient.setIdCard(trimToNull(req.getIdCard()));
        patient.setAllergyHistory(StringUtils.hasText(req.getAllergyHistory())
                ? req.getAllergyHistory().trim() : DEFAULT_ALLERGY);
        patient.setPastHistory(trimToNull(req.getPastHistory()));
        patient.setCreatorId(assignedOwner.getId());
        patient.setDeleted(0);
        patientInfoMapper.insert(patient);

        // 管理员代建时同事务写入不含敏感信息的固定格式审计摘要，保留真实操作人溯源
        if (operatorIsAdmin && sysOperationLogMapper != null) {
            recordProxyCreateAuditLog(patient.getId(), assignedOwner.getId());
        }

        return toPatientVO(patient, 0L, assignedOwner);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PatientVO updatePatient(Long id, UpdatePatientReq req) {
        // 严格锁顺序：sys_user → patient_info，基于锁后最新账号状态与角色复核归属
        Long currentUserId = UserContext.getUserId();
        SysUser dbUser = lockAndVerifyActiveUser(currentUserId);
        PatientInfo patient = id == null ? null : patientInfoMapper.selectByIdForUpdate(id);
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        checkPatientOwnership(patient, dbUser, currentUserId);

        // 显式 set 更新，避免 MyBatis-Plus updateById 忽略 null 导致无法清空既往史/电话
        LambdaUpdateWrapper<PatientInfo> updateWrapper = Wrappers.lambdaUpdate(PatientInfo.class)
                .eq(PatientInfo::getId, id)
                .set(PatientInfo::getName, req.getName().trim())
                .set(PatientInfo::getGender, StringUtils.hasText(req.getGender()) ? req.getGender() : DEFAULT_GENDER)
                .set(PatientInfo::getAge, req.getAge() != null ? req.getAge() : 0)
                .set(PatientInfo::getAllergyHistory, StringUtils.hasText(req.getAllergyHistory())
                        ? req.getAllergyHistory().trim() : DEFAULT_ALLERGY)
                .set(PatientInfo::getPastHistory, trimToNull(req.getPastHistory()));

        // 脱敏防二次覆盖：phone / idCard 为 null 或包含 * 时保留数据库原值
        if (req.getPhone() != null && !req.getPhone().contains("*")) {
            updateWrapper.set(PatientInfo::getPhone, trimToNull(req.getPhone()));
        }
        if (req.getIdCard() != null && !req.getIdCard().contains("*")) {
            updateWrapper.set(PatientInfo::getIdCard, trimToNull(req.getIdCard()));
        }
        patientInfoMapper.update(null, updateWrapper);

        // 更新后回读并组装 VO，避免再次依赖 ThreadLocal 中的旧角色做二次鉴权
        PatientInfo updated = patientInfoMapper.selectById(id);
        if (updated == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        return buildPatientVO(updated);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePatient(Long id) {
        // 严格锁顺序：sys_user → patient_info，锁后确认无在用病历再逻辑删除
        Long currentUserId = UserContext.getUserId();
        SysUser dbUser = lockAndVerifyActiveUser(currentUserId);
        PatientInfo patient = id == null ? null : patientInfoMapper.selectByIdForUpdate(id);
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        checkPatientOwnership(patient, dbUser, currentUserId);

        long activeRecordCount = medicalRecordMapper.countActiveByPatientId(id);
        if (activeRecordCount > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "该患者存在关联病历，无法删除");
        }
        patientInfoMapper.deleteById(id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<RecordListItemVO> listPatientRecords(Long id) {
        PatientInfo patient = getAndCheckPatient(id);

        LambdaQueryWrapper<MedicalRecord> wrapper = Wrappers.lambdaQuery(MedicalRecord.class)
                .eq(MedicalRecord::getPatientId, id);
        // 非管理员同时限定病历主管医生为本人，防止同患者跨医生病历泄露
        if (!UserContext.isAdmin()) {
            wrapper.eq(MedicalRecord::getDoctorId, UserContext.getUserId());
        }
        wrapper.orderByDesc(MedicalRecord::getVisitDate).orderByDesc(MedicalRecord::getId);
        List<MedicalRecord> records = medicalRecordMapper.selectList(wrapper);
        if (records.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> doctorIds = records.stream().map(MedicalRecord::getDoctorId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, SysUser> doctorMap = queryUserSummaries(doctorIds);

        List<RecordListItemVO> result = new ArrayList<>(records.size());
        for (MedicalRecord record : records) {
            SysUser doc = doctorMap.get(record.getDoctorId());
            RecordListItemVO vo = new RecordListItemVO();
            vo.setId(record.getId());
            vo.setRecordNo(record.getRecordNo());
            vo.setPatientId(record.getPatientId());
            vo.setPatientName(patient.getName());
            vo.setPatientGender(patient.getGender());
            vo.setPatientAge(patient.getAge());
            vo.setDoctorId(record.getDoctorId());
            vo.setDoctorName(doc != null ? doc.getRealName() : null);
            vo.setDepartment(record.getDepartment());
            vo.setVisitType(record.getVisitType());
            vo.setVisitDate(record.getVisitDate());
            vo.setTitle(record.getTitle());
            vo.setCurrentVersionId(record.getCurrentVersionId());
            vo.setCurrentVersionNo(record.getCurrentVersionNo());
            vo.setLatestReportId(record.getLatestReportId());
            vo.setLatestRiskLevel(record.getLatestRiskLevel());
            vo.setStatus(record.getStatus());
            vo.setUpdatedAt(record.getUpdatedAt());
            result.add(vo);
        }
        return result;
    }

    /**
     * 锁定并核验当前登录用户仍存在且处于启用状态（status = 1）。
     *
     * @param currentUserId 当前登录用户 ID
     * @return 加锁后的最新用户实体
     */
    private SysUser lockAndVerifyActiveUser(Long currentUserId) {
        SysUser dbUser = currentUserId == null ? null : sysUserMapper.selectByIdForUpdate(currentUserId);
        if (dbUser == null || !Integer.valueOf(1).equals(dbUser.getStatus())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在，请重新登录");
        }
        return dbUser;
    }

    /**
     * 基于锁后数据库用户实体校验患者归属权（避免依赖可能过期的 ThreadLocal 角色）。
     */
    private void checkPatientOwnership(PatientInfo patient, SysUser dbUser, Long currentUserId) {
        if (!RoleEnum.ADMIN.name().equals(dbUser.getRole())
                && !Objects.equals(patient.getCreatorId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
    }

    /**
     * 按主键升序锁定用户集合；单人时调用 selectByIdForUpdate，多人时调用 selectListByIdsForUpdate。
     */
    private Map<Long, SysUser> lockUsersInOrder(TreeSet<Long> userIds) {
        Map<Long, SysUser> lockedMap = new HashMap<>();
        if (userIds == null || userIds.isEmpty()) {
            return lockedMap;
        }
        if (userIds.size() == 1) {
            Long singleId = userIds.first();
            SysUser single = sysUserMapper.selectByIdForUpdate(singleId);
            if (single != null && single.getId() != null) {
                lockedMap.put(single.getId(), single);
            }
            return lockedMap;
        }
        List<SysUser> users = sysUserMapper.selectListByIdsForUpdate(new ArrayList<>(userIds));
        if (users != null) {
            for (SysUser u : users) {
                if (u != null && u.getId() != null) {
                    lockedMap.put(u.getId(), u);
                }
            }
        }
        return lockedMap;
    }

    /**
     * 管理员代建患者时同事务记录固定格式审计摘要日志，并通知 AOP 切面跳过通用成功日志。
     */
    private void recordProxyCreateAuditLog(Long patientId, Long ownerDoctorId) {
        String action = String.format("代建患者 P=%d 归属=%d", patientId, ownerDoctorId);
        if (action.length() > MAX_ACTION_LEN) {
            action = action.substring(0, MAX_ACTION_LEN);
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
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "写入代建患者审计日志失败，事务已回滚");
        }
        OperationLogAspect.markSuccessLogRecorded();
    }

    /**
     * 组装单个患者的详情 VO（含在用病历数与当前归属账号概要）。
     */
    private PatientVO buildPatientVO(PatientInfo patient) {
        Long recordCount = medicalRecordMapper.selectCount(
                Wrappers.lambdaQuery(MedicalRecord.class).eq(MedicalRecord::getPatientId, patient.getId()));
        SysUser creator = patient.getCreatorId() == null
                ? null : queryUserSummaries(Collections.singleton(patient.getCreatorId())).get(patient.getCreatorId());
        return toPatientVO(patient, recordCount == null ? 0L : recordCount, creator);
    }

    /**
     * 查询患者并校验当前用户归属权（越权 403，不存在 404）。
     *
     * @param id 患者 ID
     * @return 患者实体
     */
    private PatientInfo getAndCheckPatient(Long id) {
        PatientInfo patient = id == null ? null : patientInfoMapper.selectById(id);
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        if (!UserContext.isAdmin() && !Objects.equals(patient.getCreatorId(), UserContext.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
        return patient;
    }

    /**
     * 实体转 PatientVO，统一对手机号与身份证脱敏并附带归属账号角色与状态。
     */
    private PatientVO toPatientVO(PatientInfo patient, Long recordCount, SysUser creator) {
        PatientVO vo = new PatientVO();
        vo.setId(patient.getId());
        vo.setPatientNo(patient.getPatientNo());
        vo.setName(patient.getName());
        vo.setGender(patient.getGender());
        vo.setAge(patient.getAge());
        vo.setPhone(DesensitizeUtil.maskPhone(patient.getPhone()));
        vo.setIdCard(DesensitizeUtil.maskIdCard(patient.getIdCard()));
        vo.setAllergyHistory(patient.getAllergyHistory());
        vo.setPastHistory(patient.getPastHistory());
        vo.setCreatorId(patient.getCreatorId());
        if (creator != null) {
            vo.setCreatorName(creator.getRealName());
            vo.setCreatorRole(creator.getRole());
            vo.setCreatorStatus(creator.getStatus());
        }
        vo.setRecordCount(recordCount == null ? 0L : recordCount);
        vo.setCreatedAt(patient.getCreatedAt());
        vo.setUpdatedAt(patient.getUpdatedAt());
        return vo;
    }

    /**
     * 批量统计各患者名下未删除病历数（一次 IN 查询 + 内存分组计数）。
     */
    private Map<Long, Long> countRecordsByPatientIds(Collection<Long> patientIds) {
        if (patientIds == null || patientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<MedicalRecord> rows = medicalRecordMapper.selectList(
                Wrappers.lambdaQuery(MedicalRecord.class)
                        .select(MedicalRecord::getId, MedicalRecord::getPatientId)
                        .in(MedicalRecord::getPatientId, patientIds));
        return rows.stream().collect(Collectors.groupingBy(MedicalRecord::getPatientId, Collectors.counting()));
    }

    /**
     * 批量查询用户概要信息（仅只读查询 id / real_name / role / status 字段）。
     */
    private Map<Long, SysUser> queryUserSummaries(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<SysUser> users = sysUserMapper.selectList(
                Wrappers.lambdaQuery(SysUser.class)
                        .select(SysUser::getId, SysUser::getRealName, SysUser::getRole, SysUser::getStatus)
                        .in(SysUser::getId, userIds));
        Map<Long, SysUser> map = new HashMap<>();
        for (SysUser user : users) {
            map.put(user.getId(), user);
        }
        return map;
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

    /**
     * 生成唯一患者编号：PT + yyyyMMdd + 4位序号（绕过逻辑删除查全表含已删记录，并跳过本请求已冲突编号）。
     */
    private String generatePatientNo(Set<String> attemptedNos) {
        String prefix = "PT" + LocalDate.now().format(DAY_FORMATTER);
        List<String> existing = patientInfoMapper.selectRawPatientNosByPrefix(prefix);
        Set<String> usedNos = new HashSet<>(attemptedNos);
        int maxSeq = 0;
        if (existing != null) {
            for (String no : existing) {
                if (no == null) {
                    continue;
                }
                usedNos.add(no);
                maxSeq = updateMaxSeq(maxSeq, prefix, no);
            }
        }
        for (String no : attemptedNos) {
            maxSeq = updateMaxSeq(maxSeq, prefix, no);
        }
        int seq = maxSeq + 1;
        String candidate = prefix + String.format("%04d", seq);
        while (usedNos.contains(candidate)) {
            seq++;
            candidate = prefix + String.format("%04d", seq);
        }
        return candidate;
    }

    private int updateMaxSeq(int currentMax, String prefix, String no) {
        if (no != null && no.startsWith(prefix)) {
            try {
                return Math.max(currentMax, Integer.parseInt(no.substring(prefix.length())));
            } catch (NumberFormatException ignored) {
                // 非纯数字后缀忽略，不影响序号推算
            }
        }
        return currentMax;
    }

    /** 判断异常是否仅为患者编号唯一索引（uk_patient_no）冲突。 */
    static boolean isPatientNoDuplicateKey(Throwable ex) {
        boolean duplicate = false;
        boolean matchedKey = false;
        Throwable cur = ex;
        int depth = 0;
        while (cur != null && depth < 12) {
            if (cur instanceof DuplicateKeyException) {
                duplicate = true;
            }
            if (cur instanceof SQLException sqlEx && sqlEx.getErrorCode() == 1062) {
                duplicate = true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("duplicate entry")) {
                    duplicate = true;
                }
                if (lower.contains("uk_patient_no") || lower.contains("patient_no")) {
                    matchedKey = true;
                }
            }
            cur = cur.getCause();
            depth++;
        }
        return duplicate && matchedKey;
    }

    /** 页码合法性归一化（最小 1）。 */
    private long normalizePageNum(Long pageNum) {
        return pageNum == null || pageNum < 1 ? 1L : pageNum;
    }

    /** 每页条数合法性归一化（1~100）。 */
    private long normalizePageSize(Long pageSize) {
        if (pageSize == null || pageSize < 1) {
            return 10L;
        }
        return Math.min(pageSize, 100L);
    }

    /** 去除首尾空白，空白字符串转为 null。 */
    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
