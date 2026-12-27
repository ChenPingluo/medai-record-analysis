package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.PageResult;
import com.medai.common.util.DesensitizeUtil;
import com.medai.dto.patient.CreatePatientReq;
import com.medai.dto.patient.PatientVO;
import com.medai.dto.patient.UpdatePatientReq;
import com.medai.dto.record.RecordListItemVO;
import com.medai.entity.MedicalRecord;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysUser;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.PatientService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 患者档案业务实现类（成员 B）。
 *
 * <p>严格遵循数据归属隔离：非管理员仅能查看/操作 creator_id 等于本人的患者档案；列表与详情默认脱敏。</p>
 */
@Service
public class PatientServiceImpl implements PatientService {

    /** 默认未知性别编码 */
    private static final String DEFAULT_GENDER = "UNKNOWN";
    /** 默认无明确过敏史文案 */
    private static final String DEFAULT_ALLERGY = "无明确过敏史";
    /** 日期序号前缀格式 */
    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;

    private final PatientInfoMapper patientInfoMapper;
    private final MedicalRecordMapper medicalRecordMapper;
    private final SysUserMapper sysUserMapper;

    /**
     * 构造患者业务实现类。
     *
     * @param patientInfoMapper   患者 Mapper
     * @param medicalRecordMapper 病历 Mapper（用于病历数统计与删除保护）
     * @param sysUserMapper       用户 Mapper（用于组装建档医生姓名）
     */
    public PatientServiceImpl(PatientInfoMapper patientInfoMapper,
                              MedicalRecordMapper medicalRecordMapper,
                              SysUserMapper sysUserMapper) {
        this.patientInfoMapper = patientInfoMapper;
        this.medicalRecordMapper = medicalRecordMapper;
        this.sysUserMapper = sysUserMapper;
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

        // 批量统计病历数与查询建档人姓名，避免 N+1 查询
        List<Long> patientIds = records.stream().map(PatientInfo::getId).toList();
        Map<Long, Long> recordCountMap = countRecordsByPatientIds(patientIds);
        Map<Long, String> creatorNameMap = queryUserRealNames(
                records.stream().map(PatientInfo::getCreatorId).filter(Objects::nonNull).collect(Collectors.toSet()));

        List<PatientVO> voList = new ArrayList<>(records.size());
        for (PatientInfo patient : records) {
            voList.add(toPatientVO(patient,
                    recordCountMap.getOrDefault(patient.getId(), 0L),
                    creatorNameMap.get(patient.getCreatorId())));
        }
        return PageResult.of(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PatientVO getPatient(Long id) {
        PatientInfo patient = getAndCheckPatient(id);
        Long recordCount = medicalRecordMapper.selectCount(
                Wrappers.lambdaQuery(MedicalRecord.class).eq(MedicalRecord::getPatientId, id));
        String creatorName = queryUserRealNames(Collections.singleton(patient.getCreatorId())).get(patient.getCreatorId());
        return toPatientVO(patient, recordCount == null ? 0L : recordCount, creatorName);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PatientVO createPatient(CreatePatientReq req) {
        Long currentUserId = UserContext.getUserId();
        PatientInfo patient = new PatientInfo();
        patient.setPatientNo(generatePatientNo());
        patient.setName(req.getName().trim());
        patient.setGender(StringUtils.hasText(req.getGender()) ? req.getGender() : DEFAULT_GENDER);
        patient.setAge(req.getAge() != null ? req.getAge() : 0);
        patient.setPhone(trimToNull(req.getPhone()));
        patient.setIdCard(trimToNull(req.getIdCard()));
        patient.setAllergyHistory(StringUtils.hasText(req.getAllergyHistory())
                ? req.getAllergyHistory().trim() : DEFAULT_ALLERGY);
        patient.setPastHistory(trimToNull(req.getPastHistory()));
        patient.setCreatorId(currentUserId);
        patient.setDeleted(0);
        patientInfoMapper.insert(patient);

        String creatorName = queryUserRealNames(Collections.singleton(currentUserId)).get(currentUserId);
        return toPatientVO(patient, 0L, creatorName);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PatientVO updatePatient(Long id, UpdatePatientReq req) {
        getAndCheckPatient(id);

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
        return getPatient(id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePatient(Long id) {
        getAndCheckPatient(id);
        // MP 逻辑删除自动过滤 deleted=0，仅统计未删除的关联病历
        Long count = medicalRecordMapper.selectCount(
                Wrappers.lambdaQuery(MedicalRecord.class).eq(MedicalRecord::getPatientId, id));
        if (count != null && count > 0) {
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
        Map<Long, String> doctorNames = queryUserRealNames(doctorIds);

        List<RecordListItemVO> result = new ArrayList<>(records.size());
        for (MedicalRecord record : records) {
            RecordListItemVO vo = new RecordListItemVO();
            vo.setId(record.getId());
            vo.setRecordNo(record.getRecordNo());
            vo.setPatientId(record.getPatientId());
            vo.setPatientName(patient.getName());
            vo.setPatientGender(patient.getGender());
            vo.setPatientAge(patient.getAge());
            vo.setDoctorId(record.getDoctorId());
            vo.setDoctorName(doctorNames.get(record.getDoctorId()));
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
     * 实体转 PatientVO，统一对手机号与身份证脱敏。
     */
    private PatientVO toPatientVO(PatientInfo patient, Long recordCount, String creatorName) {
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
        vo.setCreatorName(creatorName);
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
     * 批量查询用户真实姓名（仅只读查询 id 与 real_name 字段）。
     */
    private Map<Long, String> queryUserRealNames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<SysUser> users = sysUserMapper.selectList(
                Wrappers.lambdaQuery(SysUser.class)
                        .select(SysUser::getId, SysUser::getRealName)
                        .in(SysUser::getId, userIds));
        Map<Long, String> map = new HashMap<>();
        for (SysUser user : users) {
            map.put(user.getId(), user.getRealName());
        }
        return map;
    }

    /**
     * 生成唯一患者编号：PT + yyyyMMdd + 4位序号（synchronized 防并发重号）。
     */
    private synchronized String generatePatientNo() {
        String prefix = "PT" + LocalDate.now().format(DAY_FORMATTER);
        List<PatientInfo> existing = patientInfoMapper.selectList(
                Wrappers.lambdaQuery(PatientInfo.class)
                        .select(PatientInfo::getPatientNo)
                        .likeRight(PatientInfo::getPatientNo, prefix));
        int maxSeq = 0;
        for (PatientInfo item : existing) {
            String no = item.getPatientNo();
            if (no != null && no.startsWith(prefix)) {
                try {
                    maxSeq = Math.max(maxSeq, Integer.parseInt(no.substring(prefix.length())));
                } catch (NumberFormatException ignored) {
                    // 非纯数字后缀忽略，不影响序号推算
                }
            }
        }
        int seq = maxSeq + 1;
        String candidate = prefix + String.format("%04d", seq);
        while (patientInfoMapper.selectCount(
                Wrappers.lambdaQuery(PatientInfo.class).eq(PatientInfo::getPatientNo, candidate)) > 0) {
            seq++;
            candidate = prefix + String.format("%04d", seq);
        }
        return candidate;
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
