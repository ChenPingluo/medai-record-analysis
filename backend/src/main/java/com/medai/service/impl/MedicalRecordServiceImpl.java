package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.medai.common.constant.RecordStatusEnum;
import com.medai.common.constant.ReportStatusEnum;
import com.medai.common.constant.VersionSourceEnum;
import com.medai.common.constant.VisitTypeEnum;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.PageResult;
import com.medai.common.util.DesensitizeUtil;
import com.medai.common.util.HashUtil;
import com.medai.dto.record.CreateRecordReq;
import com.medai.dto.record.CreateRecordVO;
import com.medai.dto.record.RecordDetailVO;
import com.medai.dto.record.RecordListItemVO;
import com.medai.dto.record.RecordVersionVO;
import com.medai.dto.record.UpdateRecordReq;
import com.medai.dto.record.UpdateRecordVO;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.SysUser;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.MedicalRecordService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * 病历与多版本管理业务实现类（成员 B）。
 *
 * <p>核心规则：
 * 1. 数据归属隔离：非管理员仅可操作 doctor_id 等于本人的病历，越权抛 403；
 * 2. 版本去重：基于原文 SHA-256 判断是否生成新版本，文本未变不递增版本号也不改病历状态；
 * 3. 原文不可变：每次原文修订均新增 medical_record_version 行，历史版本完整保留。</p>
 */
@Service
public class MedicalRecordServiceImpl implements MedicalRecordService {

    /** 病历编号日期前缀格式 */
    private static final DateTimeFormatter DAY_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE;
    /** 初始版本默认修订说明 */
    private static final String DEFAULT_INIT_NOTE = "初始录入";
    /** 日常修订默认说明 */
    private static final String DEFAULT_CHANGE_NOTE = "日常修订";

    private final MedicalRecordMapper medicalRecordMapper;
    private final MedicalRecordVersionMapper versionMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final SysUserMapper sysUserMapper;
    private final AnalysisReportMapper analysisReportMapper;

    /**
     * 构造病历业务实现类。
     *
     * @param medicalRecordMapper 病历主表 Mapper
     * @param versionMapper       病历版本 Mapper
     * @param patientInfoMapper   患者 Mapper（只读关联组装患者姓名/性别/年龄）
     * @param sysUserMapper       用户 Mapper（只读关联组装医生姓名）
     * @param analysisReportMapper 分析报告 Mapper（只读关联判断版本报告）
     */
    public MedicalRecordServiceImpl(MedicalRecordMapper medicalRecordMapper,
                                    MedicalRecordVersionMapper versionMapper,
                                    PatientInfoMapper patientInfoMapper,
                                    SysUserMapper sysUserMapper,
                                    AnalysisReportMapper analysisReportMapper) {
        this.medicalRecordMapper = medicalRecordMapper;
        this.versionMapper = versionMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.sysUserMapper = sysUserMapper;
        this.analysisReportMapper = analysisReportMapper;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PageResult<RecordListItemVO> pageRecords(Long pageNum, Long pageSize, String keyword,
                                                   String department, String status, String riskLevel, Long patientId) {
        long current = normalizePageNum(pageNum);
        long size = normalizePageSize(pageSize);

        LambdaQueryWrapper<MedicalRecord> wrapper = Wrappers.lambdaQuery(MedicalRecord.class);
        // 数据归属铁律：非管理员只能查看本人作为主管医生的病历
        if (!UserContext.isAdmin()) {
            wrapper.eq(MedicalRecord::getDoctorId, UserContext.getUserId());
        }
        if (StringUtils.hasText(department)) {
            wrapper.eq(MedicalRecord::getDepartment, department.trim());
        }
        if (StringUtils.hasText(status)) {
            wrapper.eq(MedicalRecord::getStatus, status.trim());
        }
        if (StringUtils.hasText(riskLevel)) {
            wrapper.eq(MedicalRecord::getLatestRiskLevel, riskLevel.trim());
        }
        if (patientId != null) {
            wrapper.eq(MedicalRecord::getPatientId, patientId);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 先查姓名匹配的患者 ID 集合，再组合 OR 条件（in 仅在非空时拼接，避免非法 SQL）
            List<Long> matchedPatientIds = queryPatientIdsByName(kw);
            wrapper.and(w -> {
                w.like(MedicalRecord::getRecordNo, kw).or().like(MedicalRecord::getTitle, kw);
                if (!matchedPatientIds.isEmpty()) {
                    w.or().in(MedicalRecord::getPatientId, matchedPatientIds);
                }
            });
        }
        wrapper.orderByDesc(MedicalRecord::getUpdatedAt).orderByDesc(MedicalRecord::getId);

        Page<MedicalRecord> page = medicalRecordMapper.selectPage(new Page<>(current, size), wrapper);
        List<MedicalRecord> records = page.getRecords();
        if (records == null || records.isEmpty()) {
            return PageResult.of(Collections.emptyList(), page.getTotal(), page.getCurrent(), page.getSize());
        }

        // 批量加载关联患者与主管医生信息，避免逐条 N+1 查询
        Set<Long> patientIds = records.stream().map(MedicalRecord::getPatientId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> doctorIds = records.stream().map(MedicalRecord::getDoctorId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, PatientInfo> patientMap = queryPatientsByIds(patientIds);
        Map<Long, String> doctorNameMap = queryUserRealNames(doctorIds);

        List<RecordListItemVO> voList = new ArrayList<>(records.size());
        for (MedicalRecord record : records) {
            voList.add(toListItemVO(record, patientMap.get(record.getPatientId()), doctorNameMap.get(record.getDoctorId())));
        }
        return PageResult.of(voList, page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CreateRecordVO createRecord(CreateRecordReq req) {
        Long currentUserId = UserContext.getUserId();
        // 校验患者存在且当前医生有权为其建档
        PatientInfo patient = patientInfoMapper.selectById(req.getPatientId());
        if (patient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "患者不存在");
        }
        if (!UserContext.isAdmin() && !Objects.equals(patient.getCreatorId(), currentUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该患者档案");
        }

        String visitType = StringUtils.hasText(req.getVisitType()) ? req.getVisitType() : VisitTypeEnum.OUTPATIENT.name();
        String sourceType = normalizeSourceType(req.getSourceType());

        // 1. 先插入病历主表拿到自增主键
        MedicalRecord record = new MedicalRecord();
        record.setRecordNo(generateRecordNo());
        record.setPatientId(req.getPatientId());
        record.setDoctorId(currentUserId);
        record.setDepartment(req.getDepartment().trim());
        record.setVisitType(visitType);
        record.setVisitDate(req.getVisitDate());
        record.setTitle(req.getTitle().trim());
        record.setCurrentVersionNo(1);
        record.setStatus(RecordStatusEnum.DRAFT.name());
        record.setDeleted(0);
        medicalRecordMapper.insert(record);

        // 2. 插入 v1 版本原文与哈希
        MedicalRecordVersion version = new MedicalRecordVersion();
        version.setRecordId(record.getId());
        version.setVersionNo(1);
        version.setRawContent(req.getRawContent());
        version.setContentHash(HashUtil.sha256(req.getRawContent()));
        version.setSourceType(sourceType);
        version.setFileName(trimToNull(req.getFileName()));
        version.setChangeNote(DEFAULT_INIT_NOTE);
        version.setCreatedBy(currentUserId);
        versionMapper.insert(version);

        // 3. 回填主表当前版本 ID
        medicalRecordMapper.update(null, Wrappers.lambdaUpdate(MedicalRecord.class)
                .eq(MedicalRecord::getId, record.getId())
                .set(MedicalRecord::getCurrentVersionId, version.getId()));

        return new CreateRecordVO(record.getId(), record.getRecordNo(), version.getId(), 1, RecordStatusEnum.DRAFT.name());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RecordDetailVO getRecord(Long id) {
        MedicalRecord record = getAndCheckRecord(id);
        PatientInfo patient = record.getPatientId() == null ? null : patientInfoMapper.selectById(record.getPatientId());
        String doctorName = queryUserRealNames(Collections.singleton(record.getDoctorId())).get(record.getDoctorId());
        MedicalRecordVersion currentVersion = findCurrentVersion(record);

        RecordListItemVO base = toListItemVO(record, patient, doctorName);
        RecordDetailVO vo = new RecordDetailVO();
        vo.setId(base.getId());
        vo.setRecordNo(base.getRecordNo());
        vo.setPatientId(base.getPatientId());
        vo.setPatientName(base.getPatientName());
        vo.setPatientGender(base.getPatientGender());
        vo.setPatientAge(base.getPatientAge());
        vo.setDoctorId(base.getDoctorId());
        vo.setDoctorName(base.getDoctorName());
        vo.setDepartment(base.getDepartment());
        vo.setVisitType(base.getVisitType());
        vo.setVisitDate(base.getVisitDate());
        vo.setTitle(base.getTitle());
        vo.setCurrentVersionId(base.getCurrentVersionId());
        vo.setCurrentVersionNo(base.getCurrentVersionNo());
        vo.setLatestReportId(base.getLatestReportId());
        vo.setLatestRiskLevel(base.getLatestRiskLevel());
        vo.setStatus(base.getStatus());
        vo.setUpdatedAt(base.getUpdatedAt());

        if (currentVersion != null) {
            vo.setRawContent(currentVersion.getRawContent());
            vo.setContentHash(currentVersion.getContentHash());
            vo.setSourceType(currentVersion.getSourceType());
            vo.setFileName(currentVersion.getFileName());
            vo.setChangeNote(currentVersion.getChangeNote());
        }
        if (patient != null) {
            vo.setAllergyHistory(patient.getAllergyHistory());
            vo.setPastHistory(patient.getPastHistory());
            vo.setCreatorId(patient.getCreatorId());
            vo.setPatient(new RecordDetailVO.PatientBrief(
                    patient.getId(),
                    patient.getName(),
                    patient.getGender(),
                    patient.getAge(),
                    DesensitizeUtil.maskPhone(patient.getPhone()),
                    DesensitizeUtil.maskIdCard(patient.getIdCard()),
                    patient.getAllergyHistory(),
                    patient.getPastHistory()
            ));
        }
        return vo;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UpdateRecordVO updateRecord(Long id, UpdateRecordReq req) {
        // 基准版本必填校验（N04）：防止直接调用绕过 @Valid 省略 expectedVersionId 覆盖最新内容
        if (req.getExpectedVersionId() == null || req.getExpectedVersionId() <= 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "缺少有效的编辑基准版本ID（expectedVersionId）");
        }

        // 归属权先校验（未通过直接 404/403，不抢锁）
        getAndCheckRecord(id);
        // 行级加锁串行化修订/分析/复核操作，避免并发产生孤立版本或覆盖分析状态
        MedicalRecord record = medicalRecordMapper.selectByIdForUpdate(id);
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        checkRecordOwnership(record);
        // 分析中状态禁止编辑，避免并发覆盖正在解析的原文
        if (RecordStatusEnum.ANALYZING.name().equals(record.getStatus())) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历正在分析中，请稍后再编辑");
        }

        MedicalRecordVersion currentVersion = findCurrentVersion(record);
        if (currentVersion == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历当前版本不存在");
        }

        // 基于实际存储原文计算哈希，避免历史/种子占位摘要导致正文未改误建新版本（N03）
        String newHash = HashUtil.sha256(req.getRawContent());
        String oldHash = currentVersion.getRawContent() != null
                ? HashUtil.sha256(currentVersion.getRawContent())
                : currentVersion.getContentHash();
        String department = req.getDepartment().trim();
        String visitType = StringUtils.hasText(req.getVisitType()) ? req.getVisitType() : VisitTypeEnum.OUTPATIENT.name();
        Long expectedVersionId = record.getCurrentVersionId();

        // 乐观并发基准校验（N01 / N04）：正文与元数据分支均要求打开时的基准版本与数据库最新版本一致
        if (!Objects.equals(req.getExpectedVersionId(), expectedVersionId)) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "病历已被其他页面或操作更新（当前最新版本已变更），请先对比最新正文后再保存");
        }
        // 纯元数据快照并发校验（N05）：打开页后若其他页面修改了科室/类型/日期/标题，同样返回 409 阻止静默覆盖
        if (!StringUtils.hasText(req.getExpectedDepartment()) || !StringUtils.hasText(req.getExpectedVisitType())
                || req.getExpectedVisitDate() == null || !StringUtils.hasText(req.getExpectedTitle())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请提交打开编辑页时的完整病历基础信息");
        }
        if (!Objects.equals(req.getExpectedDepartment().trim(), record.getDepartment())
                || !Objects.equals(req.getExpectedVisitType().trim(), record.getVisitType())
                || !Objects.equals(req.getExpectedVisitDate(), record.getVisitDate())
                || !Objects.equals(req.getExpectedTitle().trim(), record.getTitle())) {
            throw new BusinessException(ErrorCode.CONFLICT,
                    "病历已被其他页面或操作更新（病历基础信息已变更），请先对比最新内容后再保存");
        }

        // 分支一：原文哈希未变化——只更新元数据，不新建版本、不改变病历状态（FT-06）
        if (newHash.equals(oldHash)) {
            LambdaUpdateWrapper<MedicalRecord> metaWrapper = Wrappers.lambdaUpdate(MedicalRecord.class)
                    .eq(MedicalRecord::getId, id)
                    .ne(MedicalRecord::getStatus, RecordStatusEnum.ANALYZING.name())
                    .set(MedicalRecord::getDepartment, department)
                    .set(MedicalRecord::getVisitType, visitType)
                    .set(MedicalRecord::getVisitDate, req.getVisitDate())
                    .set(MedicalRecord::getTitle, req.getTitle().trim());
            applyVersionGuard(metaWrapper, expectedVersionId);
            int metaRows = medicalRecordMapper.update(null, metaWrapper);
            if (metaRows == 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "病历状态或版本已变更，请刷新后重试");
            }
            return new UpdateRecordVO(id, currentVersion.getId(), currentVersion.getVersionNo(), false, record.getStatus());
        }

        // 分支二：原文发生变化——生成新版本号、清空旧报告/旧风险指针并重置为待分析 DRAFT（历史报告保留供查阅）
        String sourceType = normalizeSourceType(req.getSourceType());
        Integer baseVersionNo = record.getCurrentVersionNo() != null ? record.getCurrentVersionNo() : currentVersion.getVersionNo();
        int nextVersionNo = Math.max(baseVersionNo, currentVersion.getVersionNo() == null ? 0 : currentVersion.getVersionNo()) + 1;

        MedicalRecordVersion newVersion = new MedicalRecordVersion();
        newVersion.setRecordId(id);
        newVersion.setVersionNo(nextVersionNo);
        newVersion.setRawContent(req.getRawContent());
        newVersion.setContentHash(newHash);
        newVersion.setSourceType(sourceType);
        newVersion.setFileName(trimToNull(req.getFileName()));
        newVersion.setChangeNote(StringUtils.hasText(req.getChangeNote()) ? req.getChangeNote().trim() : DEFAULT_CHANGE_NOTE);
        newVersion.setCreatedBy(UserContext.getUserId());
        versionMapper.insert(newVersion);

        LambdaUpdateWrapper<MedicalRecord> updateWrapper = Wrappers.lambdaUpdate(MedicalRecord.class)
                .eq(MedicalRecord::getId, id)
                .ne(MedicalRecord::getStatus, RecordStatusEnum.ANALYZING.name())
                .set(MedicalRecord::getDepartment, department)
                .set(MedicalRecord::getVisitType, visitType)
                .set(MedicalRecord::getVisitDate, req.getVisitDate())
                .set(MedicalRecord::getTitle, req.getTitle().trim())
                .set(MedicalRecord::getCurrentVersionId, newVersion.getId())
                .set(MedicalRecord::getCurrentVersionNo, nextVersionNo)
                .set(MedicalRecord::getLatestReportId, null)
                .set(MedicalRecord::getLatestRiskLevel, null)
                .set(MedicalRecord::getStatus, RecordStatusEnum.DRAFT.name());
        applyVersionGuard(updateWrapper, expectedVersionId);
        int updated = medicalRecordMapper.update(null, updateWrapper);
        if (updated == 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历状态或版本已变更，请刷新后重试");
        }

        // 将该病历下已失效的待复核报告标记为 SUPERSEDED（保留已归档 REVIEWED 报告），与工作台/历史台账口径一致（N02）
        analysisReportMapper.update(null, Wrappers.lambdaUpdate(AnalysisReport.class)
                .eq(AnalysisReport::getRecordId, id)
                .eq(AnalysisReport::getStatus, ReportStatusEnum.PENDING_REVIEW.name())
                .set(AnalysisReport::getStatus, ReportStatusEnum.SUPERSEDED.name())
                .set(AnalysisReport::getUpdatedAt, LocalDateTime.now()));

        return new UpdateRecordVO(id, newVersion.getId(), nextVersionNo, true, RecordStatusEnum.DRAFT.name());
    }

    /** 追加当前版本乐观条件，防止并发更新覆盖新版本或产生孤立版本。 */
    private void applyVersionGuard(LambdaUpdateWrapper<MedicalRecord> wrapper, Long expectedVersionId) {
        if (expectedVersionId != null) {
            wrapper.eq(MedicalRecord::getCurrentVersionId, expectedVersionId);
        } else {
            wrapper.isNull(MedicalRecord::getCurrentVersionId);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRecord(Long id) {
        getAndCheckRecord(id);
        medicalRecordMapper.deleteById(id);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<RecordVersionVO> listVersions(Long id) {
        getAndCheckRecord(id);
        List<MedicalRecordVersion> versions = versionMapper.selectList(
                Wrappers.lambdaQuery(MedicalRecordVersion.class)
                        .eq(MedicalRecordVersion::getRecordId, id)
                        .orderByDesc(MedicalRecordVersion::getVersionNo));
        if (versions.isEmpty()) {
            return Collections.emptyList();
        }

        // 批量查询这些版本名下的分析报告，按 id 倒序排列以便每组首条即最新报告
        List<Long> versionIds = versions.stream().map(MedicalRecordVersion::getId).toList();
        List<AnalysisReport> reports = analysisReportMapper.selectList(
                Wrappers.lambdaQuery(AnalysisReport.class)
                        .in(AnalysisReport::getVersionId, versionIds)
                        .orderByDesc(AnalysisReport::getId));
        Map<Long, List<AnalysisReport>> reportsByVersion = reports.stream()
                .collect(Collectors.groupingBy(AnalysisReport::getVersionId));

        List<RecordVersionVO> result = new ArrayList<>(versions.size());
        for (MedicalRecordVersion version : versions) {
            List<AnalysisReport> group = reportsByVersion.getOrDefault(version.getId(), Collections.emptyList());
            result.add(toVersionVO(version, group));
        }
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public RecordVersionVO getVersion(Long versionId) {
        MedicalRecordVersion version = versionId == null ? null : versionMapper.selectById(versionId);
        if (version == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历版本不存在");
        }
        // 通过版本所属病历校验数据归属权
        MedicalRecord record = version.getRecordId() == null ? null : medicalRecordMapper.selectById(version.getRecordId());
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        checkRecordOwnership(record);

        List<AnalysisReport> reports = analysisReportMapper.selectList(
                Wrappers.lambdaQuery(AnalysisReport.class)
                        .eq(AnalysisReport::getVersionId, versionId)
                        .orderByDesc(AnalysisReport::getId));
        return toVersionVO(version, reports);
    }

    /**
     * 查询病历并校验归属权（404 优先判断存在性，非本人非管理员返回 403）。
     */
    private MedicalRecord getAndCheckRecord(Long id) {
        MedicalRecord record = id == null ? null : medicalRecordMapper.selectById(id);
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        checkRecordOwnership(record);
        return record;
    }

    /**
     * 校验当前登录人对病历的归属权。
     */
    private void checkRecordOwnership(MedicalRecord record) {
        if (!UserContext.isAdmin() && !Objects.equals(record.getDoctorId(), UserContext.getUserId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
    }

    /**
     * 查找病历当前最新版本：优先按 currentVersionId 查，缺失时回退按 version_no 倒序取第一条。
     */
    private MedicalRecordVersion findCurrentVersion(MedicalRecord record) {
        if (record.getCurrentVersionId() != null) {
            MedicalRecordVersion version = versionMapper.selectById(record.getCurrentVersionId());
            if (version != null) {
                return version;
            }
        }
        List<MedicalRecordVersion> latest = versionMapper.selectList(
                Wrappers.lambdaQuery(MedicalRecordVersion.class)
                        .eq(MedicalRecordVersion::getRecordId, record.getId())
                        .orderByDesc(MedicalRecordVersion::getVersionNo)
                        .last("LIMIT 1"));
        return latest.isEmpty() ? null : latest.get(0);
    }

    /**
     * 组装版本 VO：id/versionId 同值；reportId/latestReportId 优先最新非替代报告，否则最新报告。
     *
     * @param version 版本实体
     * @param reports 该版本的报告列表（须已按 id 倒序）
     */
    private RecordVersionVO toVersionVO(MedicalRecordVersion version, List<AnalysisReport> reports) {
        RecordVersionVO vo = new RecordVersionVO();
        vo.setId(version.getId());
        vo.setVersionId(version.getId());
        vo.setRecordId(version.getRecordId());
        vo.setVersionNo(version.getVersionNo());
        vo.setRawContent(version.getRawContent());
        vo.setContentHash(version.getContentHash());
        vo.setSourceType(version.getSourceType());
        vo.setFileName(version.getFileName());
        vo.setChangeNote(version.getChangeNote());
        vo.setCreatedBy(version.getCreatedBy());
        vo.setCreatedAt(version.getCreatedAt());

        boolean hasReport = reports != null && !reports.isEmpty();
        Long selectedReportId = null;
        if (hasReport) {
            selectedReportId = reports.stream()
                    .filter(r -> !ReportStatusEnum.SUPERSEDED.name().equals(r.getStatus()))
                    .map(AnalysisReport::getId)
                    .findFirst()
                    .orElse(reports.get(0).getId());
        }
        vo.setHasReport(hasReport);
        vo.setReportId(selectedReportId);
        vo.setLatestReportId(selectedReportId);
        return vo;
    }

    /**
     * 病历实体转列表项 VO（补齐患者与主管医生姓名）。
     */
    private RecordListItemVO toListItemVO(MedicalRecord record, PatientInfo patient, String doctorName) {
        RecordListItemVO vo = new RecordListItemVO();
        vo.setId(record.getId());
        vo.setRecordNo(record.getRecordNo());
        vo.setPatientId(record.getPatientId());
        if (patient != null) {
            vo.setPatientName(patient.getName());
            vo.setPatientGender(patient.getGender());
            vo.setPatientAge(patient.getAge());
        }
        vo.setDoctorId(record.getDoctorId());
        vo.setDoctorName(doctorName);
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
        return vo;
    }

    /** 按姓名关键字模糊匹配患者 ID 列表。 */
    private List<Long> queryPatientIdsByName(String keyword) {
        List<PatientInfo> patients = patientInfoMapper.selectList(
                Wrappers.lambdaQuery(PatientInfo.class)
                        .select(PatientInfo::getId)
                        .like(PatientInfo::getName, keyword));
        return patients.stream().map(PatientInfo::getId).toList();
    }

    /** 批量查询患者实体 Map（id -> PatientInfo）。 */
    private Map<Long, PatientInfo> queryPatientsByIds(Collection<Long> patientIds) {
        if (patientIds == null || patientIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<PatientInfo> patients = patientInfoMapper.selectList(
                Wrappers.lambdaQuery(PatientInfo.class).in(PatientInfo::getId, patientIds));
        Map<Long, PatientInfo> map = new HashMap<>();
        for (PatientInfo patient : patients) {
            map.put(patient.getId(), patient);
        }
        return map;
    }

    /** 批量查询用户真实姓名 Map（id -> realName，仅只读必要字段）。 */
    private Map<Long, String> queryUserRealNames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> validIds = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (validIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<SysUser> users = sysUserMapper.selectList(
                Wrappers.lambdaQuery(SysUser.class)
                        .select(SysUser::getId, SysUser::getRealName)
                        .in(SysUser::getId, validIds));
        Map<Long, String> map = new HashMap<>();
        for (SysUser user : users) {
            map.put(user.getId(), user.getRealName());
        }
        return map;
    }

    /** 来源类型归一化与合法性校验。 */
    private String normalizeSourceType(String sourceType) {
        if (!StringUtils.hasText(sourceType)) {
            return VersionSourceEnum.MANUAL.name();
        }
        String value = sourceType.trim();
        if (VersionSourceEnum.MANUAL.name().equals(value) || VersionSourceEnum.FILE_UPLOAD.name().equals(value)) {
            return value;
        }
        throw new BusinessException(ErrorCode.BAD_REQUEST, "来源类型取值不合法");
    }

    /** 生成唯一病历编号：MR + yyyyMMdd + 4位序号（synchronized 防并发重号）。 */
    private synchronized String generateRecordNo() {
        String prefix = "MR" + LocalDate.now().format(DAY_FORMATTER);
        List<MedicalRecord> existing = medicalRecordMapper.selectList(
                Wrappers.lambdaQuery(MedicalRecord.class)
                        .select(MedicalRecord::getRecordNo)
                        .likeRight(MedicalRecord::getRecordNo, prefix));
        int maxSeq = 0;
        for (MedicalRecord item : existing) {
            String no = item.getRecordNo();
            if (no != null && no.startsWith(prefix)) {
                try {
                    maxSeq = Math.max(maxSeq, Integer.parseInt(no.substring(prefix.length())));
                } catch (NumberFormatException ignored) {
                    // 非纯数字后缀忽略
                }
            }
        }
        int seq = maxSeq + 1;
        String candidate = prefix + String.format("%04d", seq);
        while (medicalRecordMapper.selectCount(
                Wrappers.lambdaQuery(MedicalRecord.class).eq(MedicalRecord::getRecordNo, candidate)) > 0) {
            seq++;
            candidate = prefix + String.format("%04d", seq);
        }
        return candidate;
    }

    /** 页码归一化（最小 1）。 */
    private long normalizePageNum(Long pageNum) {
        return pageNum == null || pageNum < 1 ? 1L : pageNum;
    }

    /** 每页条数归一化（1~100）。 */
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
