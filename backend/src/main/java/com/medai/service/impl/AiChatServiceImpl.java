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
import com.medai.mapper.AiChatMessageMapper;
import com.medai.mapper.MedicalRecordMapper;
import com.medai.mapper.MedicalRecordVersionMapper;
import com.medai.mapper.PatientInfoMapper;
import com.medai.service.AiChatService;
import com.medai.service.DeepSeekClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
    private final DeepSeekProperties deepSeekProperties;
    private final DeepSeekClientService deepSeekClientService;
    private final AiModelConfigResolver modelConfigResolver;

    /**
     * 构造问答服务实现。
     */
    public AiChatServiceImpl(MedicalRecordMapper medicalRecordMapper,
                             MedicalRecordVersionMapper medicalRecordVersionMapper,
                             PatientInfoMapper patientInfoMapper,
                             AiChatMessageMapper aiChatMessageMapper,
                             DeepSeekProperties deepSeekProperties,
                             DeepSeekClientService deepSeekClientService,
                             AiModelConfigResolver modelConfigResolver) {
        this.medicalRecordMapper = medicalRecordMapper;
        this.medicalRecordVersionMapper = medicalRecordVersionMapper;
        this.patientInfoMapper = patientInfoMapper;
        this.aiChatMessageMapper = aiChatMessageMapper;
        this.deepSeekProperties = deepSeekProperties;
        this.deepSeekClientService = deepSeekClientService;
        this.modelConfigResolver = modelConfigResolver;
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
     * 发送追问：保存用户提问 → 组装脱敏上下文与同版本近 10 条历史 → 事务外调 AI → 保存助手回复。
     */
    @Override
    public ChatReplyVO sendChat(Long recordId, SendChatReq req) {
        MedicalRecord record = checkRecordAccess(recordId);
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

        MedicalRecordVersion version = resolveVersion(record, req.getVersionId());
        PatientInfo patient = patientSafe(record.getPatientId());
        String source = deepSeekProperties.isMockEnabled() ? "MOCK" : "REAL";
        PromptTemplate defaultTemplate = modelConfigResolver.resolveActiveTemplate(null);
        AiModelConfigResolver.EffectiveModel effectiveModel = modelConfigResolver.resolveEffectiveModel(defaultTemplate);

        // 1. 落库用户消息
        AiChatMessage userMsg = new AiChatMessage();
        userMsg.setRecordId(recordId);
        userMsg.setVersionId(version.getId());
        userMsg.setUserId(userId);
        userMsg.setRole("user");
        userMsg.setContent(question);
        userMsg.setSource(source);
        userMsg.setCreatedAt(LocalDateTime.now());
        aiChatMessageMapper.insert(userMsg);

        // 2. 组装模型输入：统一脱敏 system 消息 + 仅当前选中版本的最近 10 条历史（逐条脱敏） + 当前提问（脱敏）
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

        // 3. 事务外调用 DeepSeek 多轮对话（与分析使用同一模型优先级解析结果）
        DeepSeekClientService.ChatResult chatResult = deepSeekClientService.chat(
                llmMessages, effectiveModel.modelName(), new BigDecimal("0.3"));
        String answer = chatResult != null && StringUtils.hasText(chatResult.content())
                ? chatResult.content() : "AI 暂未生成有效回复，请稍后重试。";
        String replySource = chatResult != null && StringUtils.hasText(chatResult.source())
                ? chatResult.source() : source;
        String usedModel = chatResult != null && StringUtils.hasText(chatResult.modelName())
                ? chatResult.modelName() : effectiveModel.modelName();

        // 4. 落库助手回复消息
        AiChatMessage assistantMsg = new AiChatMessage();
        assistantMsg.setRecordId(recordId);
        assistantMsg.setVersionId(version.getId());
        assistantMsg.setUserId(userId);
        assistantMsg.setRole("assistant");
        assistantMsg.setContent(answer);
        assistantMsg.setSource(replySource);
        assistantMsg.setCreatedAt(LocalDateTime.now());
        aiChatMessageMapper.insert(assistantMsg);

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
        checkRecordAccess(recordId);
        Long userId = requireCurrentUserId();
        aiChatMessageMapper.delete(new LambdaQueryWrapper<AiChatMessage>()
                .eq(AiChatMessage::getRecordId, recordId)
                .eq(AiChatMessage::getUserId, userId));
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

    private PatientInfo patientSafe(Long patientId) {
        PatientInfo p = patientId != null ? patientInfoMapper.selectById(patientId) : null;
        return p != null ? p : new PatientInfo();
    }
}
