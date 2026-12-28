package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.config.DeepSeekProperties;
import com.medai.dto.chat.ChatMessageVO;
import com.medai.dto.chat.ChatReplyVO;
import com.medai.dto.chat.SendChatReq;
import com.medai.entity.AiChatMessage;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;
import com.medai.entity.SysUser;
import com.medai.mapper.AiChatMessageMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.mapper.SysUserMapper;
import com.medai.service.AiChatService;
import com.medai.service.DeepSeekClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 单病历上下文 AI 多轮问答服务实现。
 *
 * <p>核心约束：
 * 1. 所有读写严格隔离 user_id，防止医生之间对话串扰；
 * 2. 整份病历的历史消息可查询（标注 versionNo），但注入模型的历史上下文严格限定为当前选中版本，避免旧版本回答污染新版；
 * 3. 与智能分析共用 {@link ModelInputBuilder} 与 {@link AiModelConfigResolver}，统一脱敏边界与模型优先级；
 * 4. 外部 AI HTTP 调用不包裹在事务中。</p>
 */
@Slf4j
@Service
public class AiChatServiceImpl implements AiChatService {

    /** 携带的最近历史对话条数上限 */
    private static final int MAX_HISTORY_TURNS = 10;

    private final MedicalRecordMapper medicalRecordMapper;
    private final MedicalRecordVersionMapper medicalRecordVersionMapper;
    private final PatientInfoMapper patientInfoMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final SysUserMapper sysUserMapper;
    private final DeepSeekProperties deepSeekProperties;
    private final DeepSeekClientService deepSeekClientService;
    private final AiModelConfigResolver modelConfigResolver;
    private final TransactionTemplate transactionTemplate;

    /**
     * 构造问答服务实现。
     */
    public AiChatServiceImpl(MedicalRecordMapper medicalRecordMapper,
                             MedicalRecordVersionMapper medicalRecordVersionMapper,
                             PatientInfoMapper patientInfoMapper,
                             AiChatMessageMapper aiChatMessageMapper,
                             SysUserMapper sysUserMapper,
                             DeepSeekProperties deepSeekProperties,
                             DeepSeekClientService deepSeekClientService,
                             AiModelConfigResolver modelConfigResolver,
                             PlatformTransactionManager transactionManager) {
        this.medicalRecordMapper = medicalRecordMapper;
        this.medicalRecordVersionMapper = medicalRecordVersionMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.aiChatMessageMapper = aiChatMessageMapper;
        this.sysUserMapper = sysUserMapper;
        this.deepSeekProperties = deepSeekProperties;
        this.deepSeekClientService = deepSeekClientService;
        this.modelConfigResolver = modelConfigResolver;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    @Override
    public List<ChatMessageVO> listChats(Long recordId) {
        checkRecordAccess(recordId);
        Long userId = requireCurrentUserId();
        List<AiChatMessage> list = aiChatMessageMapper.selectList(new LambdaQueryWrapper<AiChatMessage>()
                .eq(AiChatMessage::getRecordId, recordId)
                .eq(AiChatMessage::getUserId, userId)
                .orderByAsc(AiChatMessage::getCreatedAt)
                .orderByAsc(AiChatMessage::getId));
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> versionIds = list.stream()
                .map(AiChatMessage::getVersionId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Integer> versionNoMap = versionIds.isEmpty()
                ? Collections.emptyMap()
                : medicalRecordVersionMapper.selectBatchIds(versionIds).stream()
                .collect(Collectors.toMap(MedicalRecordVersion::getId, MedicalRecordVersion::getVersionNo, (a, b) -> a));

        List<ChatMessageVO> voList = new ArrayList<>(list.size());
        for (AiChatMessage m : list) {
            voList.add(new ChatMessageVO(
                    m.getId(),
                    m.getRecordId(),
                    m.getVersionId(),
                    versionNoMap.get(m.getVersionId()),
                    m.getRole(),
                    m.getContent(),
                    m.getSource(),
                    m.getCreatedAt()));
        }
        return voList;
    }

    /**
     * 发送追问：短事务1加锁校验并落库用户提问 → 事务外组装脱敏上下文与同版本近 10 条历史并调 AI → 短事务2重新加锁校验并落库助手回复。
     */
    @Override
    public ChatReplyVO sendChat(Long recordId, SendChatReq req) {
        Long userId = requireCurrentUserId();
        if (req == null || !StringUtils.hasText(req.getQuestion())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "提问内容不能为空");
        }
        String question = req.getQuestion().trim();
        if (question.isEmpty()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "提问内容不能为空");
        }
        if (question.length() > 500) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "提问内容最长500字");
        }

        String source = deepSeekProperties.isMockEnabled() ? "MOCK" : "REAL";
        PromptTemplate defaultTemplate = modelConfigResolver.resolveActiveTemplate(null);
        AiModelConfigResolver.EffectiveModel effectiveModel = modelConfigResolver.resolveEffectiveModel(defaultTemplate);

        // 1. 短事务1：按 sys_user → patient_info → medical_record 加锁复核权限后落库用户消息，提交即释放行锁
        LockedChatContext startCtx = runInTransaction(() -> {
            LockedAccess access = lockAndVerifyRecordAccess(recordId, userId);
            MedicalRecordVersion version = resolveVersion(access.record(), req.getVersionId());

            AiChatMessage msg = new AiChatMessage();
            msg.setRecordId(recordId);
            msg.setVersionId(version.getId());
            msg.setUserId(userId);
            msg.setRole("user");
            msg.setContent(question);
            msg.setSource(source);
            msg.setCreatedAt(LocalDateTime.now());
            aiChatMessageMapper.insert(msg);
            return new LockedChatContext(access.record(), access.patient(), version, msg);
        });

        MedicalRecord record = startCtx.record();
        PatientInfo patient = startCtx.patient();
        MedicalRecordVersion version = startCtx.version();
        AiChatMessage userMsg = startCtx.userMsg();

        // 2. 非事务阶段：组装脱敏 system 消息 + 仅当前选中版本的最近 10 条历史（逐条脱敏） + 当前提问（脱敏）
        List<Map<String, String>> llmMessages = new ArrayList<>();
        Map<String, String> systemMsg = new HashMap<>();
        systemMsg.put("role", "system");
        systemMsg.put("content", ModelInputBuilder.buildChatSystemMessage(patient, record, version).text());
        llmMessages.add(systemMsg);

        List<AiChatMessage> historyDesc = aiChatMessageMapper.selectList(new LambdaQueryWrapper<AiChatMessage>()
                .eq(AiChatMessage::getRecordId, recordId)
                .eq(AiChatMessage::getVersionId, version.getId())
                .eq(AiChatMessage::getUserId, userId)
                .lt(AiChatMessage::getId, userMsg.getId())
                .in(AiChatMessage::getRole, List.of("user", "assistant"))
                .orderByDesc(AiChatMessage::getId)
                .last("LIMIT " + MAX_HISTORY_TURNS));
        List<AiChatMessage> history = historyDesc != null ? new ArrayList<>(historyDesc) : new ArrayList<>();
        Collections.reverse(history);
        String patientName = patient.getName();
        for (AiChatMessage m : history) {
            Map<String, String> hm = new HashMap<>();
            hm.put("role", m.getRole());
            hm.put("content", ModelInputBuilder.redactText(m.getContent(), patientName).text());
            llmMessages.add(hm);
        }
        Map<String, String> currentUserTurn = new HashMap<>();
        currentUserTurn.put("role", "user");
        currentUserTurn.put("content", ModelInputBuilder.redactText(question, patientName).text());
        llmMessages.add(currentUserTurn);

        // 3. 事务外调用 DeepSeek 多轮对话（不持有任何数据库行锁，与分析共用同一模型优先级解析结果）
        DeepSeekClientService.ChatResult chatResult = deepSeekClientService.chat(
                llmMessages, effectiveModel.modelName(), new BigDecimal("0.3"));
        String answer = chatResult != null && StringUtils.hasText(chatResult.content())
                ? chatResult.content() : "AI 暂未生成有效回复，请稍后重试。";
        String replySource = chatResult != null && StringUtils.hasText(chatResult.source())
                ? chatResult.source() : source;
        String usedModel = chatResult != null && StringUtils.hasText(chatResult.modelName())
                ? chatResult.modelName() : effectiveModel.modelName();

        // 4. 短事务2：重新按 sys_user → patient_info → medical_record 加锁复核，禁止停用/交接/删除后写入回复
        AiChatMessage assistantMsg = runInTransaction(() -> {
            lockAndVerifyRecordAccess(recordId, userId);

            AiChatMessage reply = new AiChatMessage();
            reply.setRecordId(recordId);
            reply.setVersionId(version.getId());
            reply.setUserId(userId);
            reply.setRole("assistant");
            reply.setContent(answer);
            reply.setSource(replySource);
            reply.setCreatedAt(LocalDateTime.now());
            aiChatMessageMapper.insert(reply);
            return reply;
        });

        return new ChatReplyVO(
                userMsg.getId(),
                assistantMsg.getId(),
                answer,
                replySource,
                assistantMsg.getCreatedAt(),
                version.getId(),
                version.getVersionNo(),
                usedModel,
                effectiveModel.source(),
                effectiveModel.sourceLabel());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clearChats(Long recordId) {
        Long userId = requireCurrentUserId();
        lockAndVerifyRecordAccess(recordId, userId);
        aiChatMessageMapper.delete(new LambdaQueryWrapper<AiChatMessage>()
                .eq(AiChatMessage::getRecordId, recordId)
                .eq(AiChatMessage::getUserId, userId));
    }

    /** 锁后访问上下文（病历 + 患者）。 */
    private record LockedAccess(MedicalRecord record, PatientInfo patient) {
    }

    /** 短事务1产出的锁后快照与已落库用户消息。 */
    private record LockedChatContext(MedicalRecord record, PatientInfo patient,
                                     MedicalRecordVersion version, AiChatMessage userMsg) {
    }

    /** 在短事务中执行回调（单元测试未注入事务管理器时直接执行）。 */
    private <T> T runInTransaction(Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    /**
     * 写前锁定并复核访问权：无锁预读定位 patientId，再按 sys_user → patient_info → medical_record 顺序加锁。
     * 停用抛 401，患者/病历缺失抛 404，patientId 并发变更抛 409，锁后角色或归属越权抛 403。
     */
    private LockedAccess lockAndVerifyRecordAccess(Long recordId, Long userId) {
        MedicalRecord initialRecord = recordId != null ? medicalRecordMapper.selectById(recordId) : null;
        if (initialRecord == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        Long initialPatientId = initialRecord.getPatientId();

        SysUser dbUser = sysUserMapper.selectByIdForUpdate(userId);
        if (dbUser == null || Integer.valueOf(0).equals(dbUser.getStatus())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用或不存在，请重新登录");
        }

        PatientInfo lockedPatient = initialPatientId != null
                ? patientInfoMapper.selectByIdForUpdate(initialPatientId) : null;
        if (initialPatientId != null && lockedPatient == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "关联患者不存在或已删除");
        }

        MedicalRecord lockedRecord = medicalRecordMapper.selectByIdForUpdate(recordId);
        if (lockedRecord == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        if (!Objects.equals(initialPatientId, lockedRecord.getPatientId())) {
            throw new BusinessException(ErrorCode.CONFLICT, "病历关联患者已变更，请刷新后重试");
        }
        if (!"ADMIN".equals(dbUser.getRole())
                && (lockedRecord.getDoctorId() == null || !lockedRecord.getDoctorId().equals(userId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
        return new LockedAccess(lockedRecord, lockedPatient != null ? lockedPatient : new PatientInfo());
    }

    /** 校验病历存在（404）与归属权（非 ADMIN 仅本人病历可访问，否则 403）。 */
    private MedicalRecord checkRecordAccess(Long recordId) {
        MedicalRecord record = recordId != null ? medicalRecordMapper.selectById(recordId) : null;
        if (record == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "病历不存在");
        }
        Long currentUserId = UserContext.getUserId();
        if (!UserContext.isAdmin() && (record.getDoctorId() == null || !record.getDoctorId().equals(currentUserId))) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问该数据");
        }
        return record;
    }

    /** 获取当前登录用户 ID（未登录兜底 401）。 */
    private Long requireCurrentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "登录已过期或未登录");
        }
        return userId;
    }

    /** 解析目标病历版本：指定 versionId 校验归属；为空用当前版本，再兜底最新版本。 */
    private MedicalRecordVersion resolveVersion(MedicalRecord record, Long versionId) {
        if (versionId != null) {
            MedicalRecordVersion v = medicalRecordVersionMapper.selectById(versionId);
            if (v == null) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "病历版本不存在");
            }
            if (!record.getId().equals(v.getRecordId())) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选版本不属于当前病历");
            }
            return v;
        }
        if (record.getCurrentVersionId() != null) {
            MedicalRecordVersion current = medicalRecordVersionMapper.selectById(record.getCurrentVersionId());
            if (current != null) {
                return current;
            }
        }
        MedicalRecordVersion latest = medicalRecordVersionMapper.selectOne(new LambdaQueryWrapper<MedicalRecordVersion>()
                .eq(MedicalRecordVersion::getRecordId, record.getId())
                .orderByDesc(MedicalRecordVersion::getVersionNo)
                .last("LIMIT 1"));
        if (latest == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该病历暂无可用版本内容，无法发起问答");
        }
        return latest;
    }
}
