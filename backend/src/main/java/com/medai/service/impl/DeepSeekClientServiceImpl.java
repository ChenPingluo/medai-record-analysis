package com.medai.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.util.TextMatchUtil;
import com.medai.config.DeepSeekProperties;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;
import com.medai.service.DeepSeekClientService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DeepSeek 客户端服务实现：基于 Spring RestClient 调用 OpenAI 兼容接口，并提供动态离线 Mock。
 *
 * <p>JSON 清洗 {@link #cleanAndParse(String)} 设计为无状态静态方法，便于单元测试直接验证（UT-06）。</p>
 */
@Slf4j
@Service
public class DeepSeekClientServiceImpl implements DeepSeekClientService {

    /** 内置兜底 System Prompt（当模板与 resources 均未提供时使用） */
    public static final String DEFAULT_SYSTEM_PROMPT = """
            你是一名严谨的临床病历结构化分析与病案质控助手。
            请阅读提供的【患者基础档案】、【本次就诊信息】与【病历原文】，只输出一个合法 JSON 对象（严禁输出 Markdown 代码块标记或额外解释文字），结构如下：
            {
              "riskLevel": "LOW | MEDIUM | HIGH",
              "riskReason": "150字以内综合风险判定依据",
              "summary": "100~200字精炼临床病情摘要",
              "structured": {
                "chiefComplaint": {"value": "主诉", "evidenceQuote": "逐字摘自病历原文"},
                "symptoms": [{"value": "症状描述", "evidenceQuote": "逐字摘自病历原文"}],
                "pastHistory": [{"value": "既往病史", "evidenceQuote": "逐字摘自病历原文"}],
                "allergyHistory": {"value": "过敏史（未提及填'未提及'）", "evidenceQuote": "原文片段或空串"},
                "abnormalIndicators": [{"name": "指标名", "value": "数值/表现", "interpretation": "临床意义", "evidenceQuote": "原文片段"}]
              },
              "diagnoses": [{"name": "疑似诊断名称", "confidence": "HIGH | MEDIUM | LOW", "basis": "诊断依据", "evidenceQuote": "原文片段"}],
              "suggestions": {"furtherExams": ["检查建议"], "medicationNotes": ["用药注意与禁忌"], "followUp": ["随访建议"]},
              "aiQcIssues": [{"ruleCode": "AI_QC_GENERAL", "severity": "HIGH | MEDIUM | LOW", "title": "问题标题", "description": "缺陷说明及修改建议", "evidenceQuote": "原文片段或空串"}]
            }
            核心规则：所有 evidenceQuote 必须逐字原样摘自病历原文（6~40字），严禁改写或杜撰，未提及则留空字符串；重点核查患者过敏史与病历拟用药是否冲突，冲突时 riskLevel 必须为 HIGH 并在 medicationNotes 与 aiQcIssues 中明确警示；禁止给出确定性处方剂量，仅供临床医生辅助参考。""";

    private static final String CHAT_DISCLAIMER =
            "\n\n> 免责声明：以上 AI 回答仅供临床辅助参考，不能替代执业医师最终诊断与处方决策。";

    private static final ObjectMapper CLEAN_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private static final Set<String> VALID_RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> VALID_CONFIDENCES = Set.of("HIGH", "MEDIUM", "LOW");

    /** 常见高敏药物关键词库（用于过敏冲突动态识别） */
    private static final List<String> ALLERGEN_DRUGS = List.of(
            "青霉素", "阿莫西林", "氨苄西林", "阿司匹林", "头孢", "磺胺", "布洛芬",
            "左氧氟沙星", "链霉素", "碘造影剂", "造影剂", "双氯芬酸", "塞来昔布");

    private static final Pattern CC_PATTERN =
            Pattern.compile("(?:主诉|Chief Complaint)\\s*[:：]\\s*([^\\n。；;]+)");
    private static final Pattern PAST_PATTERN =
            Pattern.compile("(?:既往史|既往病史)\\s*[:：]\\s*([^\\n]+)");
    private static final Pattern ALLERGY_PATTERN =
            Pattern.compile("过敏史\\s*[:：]\\s*([^\\n]+)");
    private static final Pattern SYMPTOM_KEYWORD_PATTERN = Pattern.compile(
            "胸骨后压榨样疼痛|胸骨后闷痛|胸闷|胸痛|心悸|心慌|咳嗽|咳黄脓痰|咳痰|气促|气喘|喘息|头晕|乏力|发热|低热|恶心|呕吐|腹痛|大汗淋漓|出冷汗|大汗");
    private static final Pattern MED_PLAN_PATTERN = Pattern.compile(
            "(?:拟予|拟用|口服|使用|给予|静滴|静脉滴注|应用|用药)[^\\n。]{0,36}");

    /** 异常指标探测规则：名称 + 正则 + 临床解读 */
    private static final List<String[]> INDICATOR_RULES = List.of(
            new String[]{"血压", "BP\\s*\\d+\\s*/\\s*\\d+(?:\\s*mmHg)?", "血压测量值，持续≥140/90mmHg提示血压升高，需警惕靶器官损害"},
            new String[]{"体温", "(?<![A-Za-z])T\\s*\\d{2}(?:\\.\\d+)?\\s*℃?", "体温升高（>37.2℃）提示发热，需排查感染因素"},
            new String[]{"脉搏/心率", "(?<![A-Za-z])(?:HR|P)\\s*\\d+\\s*(?:次/分|bpm)?|心率\\s*\\d+\\s*次/分", "成人静息心率正常60~100次/分，增快可见于疼痛、发热、心律失常等"},
            new String[]{"血氧饱和度", "SpO2\\s*\\d+%?", "正常SpO2一般≥95%，偏低提示存在低氧血症或通气换气障碍"},
            new String[]{"心电图ST段", "(?:V\\d(?:-V?\\d+)?导联)?ST段[^\\n，。；]{0,25}", "ST段弓背向上抬高或动态改变高度提示急性心肌缺血/损伤"},
            new String[]{"肌钙蛋白", "(?:hs-cTnI|肌钙蛋白[IT]?)[^\\n，。；]{0,25}", "心肌损伤标志物显著升高是急性心肌梗死的重要客观依据"},
            new String[]{"血糖", "(?:空腹血糖|血糖)\\s*[:：]?\\s*\\d+(?:\\.\\d+)?\\s*(?:mmol/L)?", "血糖升高提示糖代谢异常或应激性高血糖，需结合糖化血红蛋白评估"},
            new String[]{"血常规白细胞", "WBC\\s*\\d+(?:\\.\\d+)?(?:×10\\^9/L)?", "白细胞计数升高常提示细菌感染或急性炎症反应"},
            new String[]{"C反应蛋白", "CRP\\s*\\d+(?:\\.\\d+)?\\s*(?:mg/L)?", "CRP升高提示体内存在炎症反应，辅助判断感染严重程度"}
    );

    private final DeepSeekProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final String normalizedBaseUrl;

    /**
     * 构造 DeepSeek 客户端实现，并在内部构建带超时配置的 RestClient。
     *
     * @param properties DeepSeek 配置属性（从环境变量注入 Key）
     */
    public DeepSeekClientServiceImpl(DeepSeekProperties properties) {
        this.properties = properties;
        int timeoutSec = properties.getTimeoutSeconds() > 0 ? properties.getTimeoutSeconds() : 60;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10000);
        factory.setReadTimeout(timeoutSec * 1000);

        String base = StringUtils.hasText(properties.getBaseUrl())
                ? properties.getBaseUrl().trim() : "https://api.deepseek.com";
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        this.normalizedBaseUrl = base;
        this.restClient = RestClient.builder()
                .baseUrl(base)
                .requestFactory(factory)
                .build();
    }

    /**
     * 清洗并解析 DeepSeek 返回文本为结构化载荷（UT-06 核心被测方法）。
     *
     * <p>流程：去除 Markdown 代码块标记 → 截取首尾花括号子串 → Jackson 反序列化 → 必填校验与枚举/空值归一化。</p>
     *
     * @param rawText 模型返回原始文本
     * @return 非空且字段归一化后的结构化载荷
     */
    public static AiAnalysisPayload cleanAndParse(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回内容为空，请重试");
        }
        String cleaned = rawText.replaceAll("(?i)```\\s*json", "").replace("```", "").trim();
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        if (firstBrace < 0 || lastBrace <= firstBrace) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回非有效JSON格式，请重试");
        }

        AiAnalysisPayload payload;
        try {
            payload = CLEAN_MAPPER.readValue(cleaned.substring(firstBrace, lastBrace + 1), AiAnalysisPayload.class);
        } catch (JsonProcessingException e) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回JSON解析失败，请重试");
        }

        if (payload == null || !StringUtils.hasText(payload.getSummary())) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回内容缺失关键摘要，请重试");
        }
        normalizePayload(payload);
        return payload;
    }

    /**
     * 对解析后的载荷执行严格风险枚举校验及非关键集合兜底归一化（供真实解析与外部传入载荷统一复用）。
     *
     * @param payload 待归一化载荷
     */
    public static void normalizePayload(AiAnalysisPayload payload) {
        if (!StringUtils.hasText(payload.getRiskLevel())) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回内容缺失风险等级（riskLevel），请重试");
        }
        String riskUpper = payload.getRiskLevel().trim().toUpperCase(Locale.ROOT);
        if (!VALID_RISK_LEVELS.contains(riskUpper)) {
            throw new BusinessException(ErrorCode.AI_ERROR, "AI返回风险等级非法（仅允许 LOW/MEDIUM/HIGH），请重试");
        }
        payload.setRiskLevel(riskUpper);
        payload.setRiskReason(limitText(payload.getRiskReason(), 480));

        AiAnalysisPayload.StructuredInfo structured = payload.getStructured();
        if (structured == null) {
            structured = new AiAnalysisPayload.StructuredInfo();
            payload.setStructured(structured);
        }
        if (structured.getChiefComplaint() == null) {
            structured.setChiefComplaint(defaultEvidenceField("未提及"));
        }
        if (structured.getAllergyHistory() == null) {
            structured.setAllergyHistory(defaultEvidenceField("未提及"));
        }
        if (structured.getSymptoms() == null) {
            structured.setSymptoms(new ArrayList<>());
        }
        if (structured.getPastHistory() == null) {
            structured.setPastHistory(new ArrayList<>());
        }
        if (structured.getAbnormalIndicators() == null) {
            structured.setAbnormalIndicators(new ArrayList<>());
        }

        if (payload.getDiagnoses() == null) {
            payload.setDiagnoses(new ArrayList<>());
        } else {
            for (AiAnalysisPayload.DiagnosisItem item : payload.getDiagnoses()) {
                if (item != null) {
                    item.setConfidence(normalizeLevel(item.getConfidence(), VALID_CONFIDENCES, "MEDIUM"));
                    if (item.getName() == null) {
                        item.setName("疑似诊断待明确");
                    }
                    if (item.getEvidenceQuote() == null) {
                        item.setEvidenceQuote("");
                    }
                }
            }
        }

        AiAnalysisPayload.ClinicalSuggestions suggestions = payload.getSuggestions();
        if (suggestions == null) {
            suggestions = new AiAnalysisPayload.ClinicalSuggestions();
            payload.setSuggestions(suggestions);
        }
        if (suggestions.getFurtherExams() == null) {
            suggestions.setFurtherExams(new ArrayList<>());
        }
        if (suggestions.getMedicationNotes() == null) {
            suggestions.setMedicationNotes(new ArrayList<>());
        }
        if (suggestions.getFollowUp() == null) {
            suggestions.setFollowUp(new ArrayList<>());
        }

        if (payload.getAiQcIssues() == null) {
            payload.setAiQcIssues(new ArrayList<>());
        } else {
            for (AiAnalysisPayload.AiQcItem item : payload.getAiQcIssues()) {
                if (item == null) {
                    continue;
                }
                item.setSeverity(normalizeLevel(item.getSeverity(), VALID_CONFIDENCES, "MEDIUM"));
                // 保证写入 qc_issue 表（VARCHAR 限制）时绝不超长或非空
                item.setRuleCode(limitText(StringUtils.hasText(item.getRuleCode()) ? item.getRuleCode() : "AI_QC_GENERAL", 45));
                item.setTitle(limitText(StringUtils.hasText(item.getTitle()) ? item.getTitle() : "AI语义质控提醒", 100));
                item.setDescription(limitText(StringUtils.hasText(item.getDescription()) ? item.getDescription() : "建议医生人工核查并完善病历记录", 450));
                item.setEvidenceQuote(limitText(item.getEvidenceQuote(), 200));
            }
        }
    }

    @Override
    public DeepSeekResult analyze(PatientInfo patient, MedicalRecord record, MedicalRecordVersion version, PromptTemplate template) {
        AiModelConfigResolver.EffectiveModel effective = AiModelConfigResolver.resolveStatic(template, properties);
        String modelName = effective.modelName();
        long start = System.currentTimeMillis();

        if (properties.isMockEnabled()) {
            // 模拟短暂推理延迟，让前端能够看到加载进度动效
            sleepQuietly(420 + (System.nanoTime() % 260));
            PatientInfo safePatient = patient != null ? patient : new PatientInfo();
            AiAnalysisPayload payload = buildMockPayload(safePatient, record, version);
            String rawJson = toJsonSafe(payload);
            int durationMs = (int) (System.currentTimeMillis() - start);
            return new DeepSeekResult(payload, rawJson, "MOCK", modelName, durationMs);
        }

        String apiKey = requireApiKey();
        String systemPrompt = template != null && StringUtils.hasText(template.getSystemPrompt())
                ? template.getSystemPrompt() : DEFAULT_SYSTEM_PROMPT;
        String userMessage = buildAnalysisUserMessage(patient, record, version);
        double temperature = template != null && template.getTemperature() != null
                ? template.getTemperature().doubleValue() : 0.2;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", modelName);
        body.put("temperature", temperature);
        // 推理型模型会先消耗 reasoning tokens，预留足够额度避免正文 JSON 被截断
        body.put("max_tokens", 8192);
        body.put("response_format", Map.of("type", "json_object"));
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", userMessage));
        body.put("messages", messages);

        String content = executeChatCompletions(body, apiKey);
        AiAnalysisPayload payload = cleanAndParse(content);
        int durationMs = (int) (System.currentTimeMillis() - start);
        return new DeepSeekResult(payload, content, "REAL", modelName, durationMs);
    }

    @Override
    public ChatResult chat(List<Map<String, String>> messages, String modelName, BigDecimal temperature) {
        String resolvedModel = StringUtils.hasText(modelName) ? modelName.trim() : defaultModelName();
        if (properties.isMockEnabled()) {
            sleepQuietly(280);
            String mockAnswer = buildMockChatReply(messages);
            return new ChatResult(mockAnswer, "MOCK", resolvedModel);
        }

        String apiKey = requireApiKey();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolvedModel);
        body.put("temperature", temperature != null ? temperature.doubleValue() : 0.3);
        body.put("max_tokens", 8192);
        // 注意：对话问答严禁传 response_format=json_object，否则模型无法正常输出自然语言回复
        body.put("messages", messages == null ? List.of() : messages);

        String content = executeChatCompletions(body, apiKey);
        return new ChatResult(content, "REAL", resolvedModel);
    }

    /**
     * 执行 POST /chat/completions HTTP 调用并提取 choices[0].message.content，统一异常映射。
     */
    private String executeChatCompletions(Map<String, Object> body, String apiKey) {
        try {
            String responseBody = restClient.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            if (!StringUtils.hasText(responseBody)) {
                throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 返回空响应，请稍后重试");
            }
            JsonNode root = CLEAN_MAPPER.readTree(responseBody);
            if (root == null) {
                throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 响应解析失败，请稍后重试");
            }
            JsonNode choices = root.get("choices");
            if (choices == null || !choices.isArray() || choices.isEmpty()) {
                JsonNode errNode = root.get("error");
                if (errNode != null && !errNode.isNull()) {
                    String errMsg = errNode.has("message") ? errNode.get("message").asText() : errNode.toString();
                    throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 接口调用失败：" + limitText(errMsg, 200));
                }
                throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 返回结果缺少 choices，请稍后重试");
            }
            JsonNode contentNode = choices.get(0).path("message").path("content");
            String content = contentNode.isTextual() ? contentNode.asText() : null;
            if (!StringUtils.hasText(content)) {
                throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 返回内容为空，请稍后重试");
            }
            return content;
        } catch (BusinessException e) {
            throw e;
        } catch (ResourceAccessException e) {
            log.warn("DeepSeek 网络访问异常或响应超时: {}", e.getMessage());
            throw new BusinessException(ErrorCode.AI_TIMEOUT, "DeepSeek 响应超时，请稍后重试");
        } catch (HttpStatusCodeException e) {
            log.warn("DeepSeek HTTP 错误 status={}, body={}", e.getStatusCode().value(), limitText(e.getResponseBodyAsString(), 300));
            throw new BusinessException(ErrorCode.AI_ERROR,
                    "DeepSeek 接口调用失败（HTTP " + e.getStatusCode().value() + "），请检查 API Key 或额度");
        } catch (RestClientResponseException e) {
            log.warn("DeepSeek 响应异常 status={}: {}", e.getStatusCode().value(), e.getMessage());
            throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 接口调用失败，请检查 API Key 或额度");
        } catch (RestClientException e) {
            log.warn("DeepSeek RestClient 异常: {}", e.getMessage());
            throw new BusinessException(ErrorCode.AI_ERROR, "DeepSeek 接口调用失败，请稍后重试");
        } catch (Exception e) {
            if (e instanceof BusinessException be) {
                throw be;
            }
            log.error("DeepSeek 调用未预期异常", e);
            throw new BusinessException(ErrorCode.AI_ERROR,
                    "DeepSeek 接口调用失败，请稍后重试" + (StringUtils.hasText(e.getMessage()) ? "：" + limitText(e.getMessage(), 120) : ""));
        }
    }

    /** 获取 API Key，未配置时直接抛 502，绝不发出无 Key 请求。 */
    private String requireApiKey() {
        String apiKey = properties.getApiKey();
        if (!StringUtils.hasText(apiKey)) {
            throw new BusinessException(ErrorCode.AI_ERROR,
                    "未配置 DeepSeek API Key（环境变量 DEEPSEEK_API_KEY），请配置后重试或开启 Mock 模式");
        }
        return apiKey.trim();
    }

    /** 默认模型名称兜底。 */
    private String defaultModelName() {
        return StringUtils.hasText(properties.getModel()) ? properties.getModel().trim() : "deepseek-chat";
    }

    /**
     * 使用与多轮问答一致的统一输入构造与脱敏器生成分析 User Message（去除患者姓名并脱敏自由文本）。
     */
    private String buildAnalysisUserMessage(PatientInfo patient, MedicalRecord record, MedicalRecordVersion version) {
        return ModelInputBuilder.buildAnalysisUserMessage(patient, record, version).text();
    }

    /**
     * 高仿真动态 Mock 载荷生成：所有 evidenceQuote 均为当前 rawContent 的真实不重叠子串。
     */
    private AiAnalysisPayload buildMockPayload(PatientInfo patient, MedicalRecord record, MedicalRecordVersion version) {
        String raw = version != null && version.getRawContent() != null ? version.getRawContent() : "";
        List<int[]> usedSpans = new ArrayList<>();

        AiAnalysisPayload payload = new AiAnalysisPayload();
        AiAnalysisPayload.StructuredInfo structured = new AiAnalysisPayload.StructuredInfo();
        payload.setStructured(structured);

        // 1. 主诉
        AiAnalysisPayload.EvidenceField chiefComplaint = extractChiefComplaint(raw, usedSpans);
        structured.setChiefComplaint(chiefComplaint);

        // 2. 过敏史（原文优先，其次患者档案兜底）
        String profileAllergy = patient.getAllergyHistory();
        Matcher algMatcher = ALLERGY_PATTERN.matcher(raw);
        AiAnalysisPayload.EvidenceField allergyField = new AiAnalysisPayload.EvidenceField();
        if (algMatcher.find()) {
            int[] span = trimBounds(raw, algMatcher.start(1), algMatcher.end(1));
            String quote = span[1] > span[0] ? raw.substring(span[0], span[1]) : "";
            allergyField.setValue(StringUtils.hasText(quote) ? quote : safeText(profileAllergy, "未提及"));
            allergyField.setEvidenceQuote(quote);
            if (StringUtils.hasText(quote)) {
                usedSpans.add(span);
            }
        } else {
            allergyField.setValue(StringUtils.hasText(profileAllergy) ? profileAllergy : "原文未明确提及");
            allergyField.setEvidenceQuote("");
        }
        structured.setAllergyHistory(allergyField);

        // 3. 异常指标（先于症状定位，保证心电/检验关键指标优先命中且不重叠）
        List<AiAnalysisPayload.AbnormalIndicator> indicators = new ArrayList<>();
        for (String[] rule : INDICATOR_RULES) {
            if (indicators.size() >= 6) {
                break;
            }
            Matcher m = Pattern.compile(rule[1]).matcher(raw);
            while (m.find()) {
                int s = m.start();
                int e = m.end();
                if (overlapsUsed(usedSpans, s, e)) {
                    continue;
                }
                String quote = raw.substring(s, e).trim();
                if (quote.length() < 2 || !isAbnormalValue(rule[0], quote)) {
                    continue;
                }
                AiAnalysisPayload.AbnormalIndicator ind = new AiAnalysisPayload.AbnormalIndicator();
                ind.setName(rule[0]);
                ind.setValue(quote);
                ind.setInterpretation(rule[2]);
                ind.setEvidenceQuote(quote);
                indicators.add(ind);
                usedSpans.add(new int[]{s, e});
                break;
            }
        }
        structured.setAbnormalIndicators(indicators);

        // 4. 核心症状（排除否认/既往史否定语境，且不与已选片段重叠）
        List<AiAnalysisPayload.EvidenceField> symptoms = new ArrayList<>();
        Set<String> seenSymptoms = new LinkedHashSet<>();
        Matcher symMatcher = SYMPTOM_KEYWORD_PATTERN.matcher(raw);
        while (symMatcher.find() && symptoms.size() < 4) {
            int ms = symMatcher.start();
            int me = symMatcher.end();
            if (isNegatedContext(raw, ms)) {
                continue;
            }
            int[] span = extractAround(raw, ms, me, 5, 10);
            if (span[1] - span[0] < 2 || overlapsUsed(usedSpans, span[0], span[1])) {
                continue;
            }
            String quote = raw.substring(span[0], span[1]);
            if (!seenSymptoms.add(quote)) {
                continue;
            }
            AiAnalysisPayload.EvidenceField field = new AiAnalysisPayload.EvidenceField();
            field.setValue(quote);
            field.setEvidenceQuote(quote);
            symptoms.add(field);
            usedSpans.add(span);
        }
        structured.setSymptoms(symptoms);

        // 5. 既往史（按逗号/分号拆分为多条真实片段）
        List<AiAnalysisPayload.EvidenceField> pastList = new ArrayList<>();
        Matcher pastMatcher = PAST_PATTERN.matcher(raw);
        if (pastMatcher.find()) {
            int gStart = pastMatcher.start(1);
            int gEnd = pastMatcher.end(1);
            Matcher partMatcher = Pattern.compile("[^，,；;\\n]+").matcher(raw.substring(gStart, gEnd));
            while (partMatcher.find() && pastList.size() < 3) {
                int s = gStart + partMatcher.start();
                int e = gStart + partMatcher.end();
                int[] span = trimBounds(raw, s, e);
                if (span[1] - span[0] < 2 || overlapsUsed(usedSpans, span[0], span[1])) {
                    continue;
                }
                String quote = raw.substring(span[0], span[1]);
                AiAnalysisPayload.EvidenceField field = new AiAnalysisPayload.EvidenceField();
                field.setValue(quote);
                field.setEvidenceQuote(quote);
                pastList.add(field);
                usedSpans.add(span);
            }
        }
        if (pastList.isEmpty() && StringUtils.hasText(patient.getPastHistory())) {
            AiAnalysisPayload.EvidenceField field = new AiAnalysisPayload.EvidenceField();
            field.setValue(patient.getPastHistory());
            field.setEvidenceQuote("");
            pastList.add(field);
        }
        structured.setPastHistory(pastList);

        // 6. 过敏药物冲突检测（拟用药语境中出现过敏药名）
        Set<String> allergens = extractAllergenKeywords(profileAllergy, raw);
        int[] conflictSpan = detectMedicationConflict(raw, allergens);
        String conflictQuote = conflictSpan != null ? raw.substring(conflictSpan[0], conflictSpan[1]) : null;
        boolean stemiEvidence = containsAny(raw, "ST段弓背", "ST段抬高", "ST段明显抬高")
                || (raw.contains("肌钙蛋白") && containsAny(raw, "明显升高", "升高", "阳性"));

        // 7. 综合风险等级
        String riskLevel;
        if (conflictSpan != null || stemiEvidence || containsAny(raw, "急性心肌梗死", "心梗")) {
            riskLevel = "HIGH";
        } else if (Pattern.compile("BP\\s*1[4-9]\\d|1[4-9]\\d\\s*/\\s*\\d+|血糖[^\\n]{0,6}(?:1[01]|\\d)\\.[0-9]|WBC\\s*1[0-9]|CRP\\s*\\d+|早搏|房性|窦性心动过速|肺炎|感染|喘息|哮鸣音|头晕").matcher(raw).find()) {
            riskLevel = "MEDIUM";
        } else {
            riskLevel = "LOW";
        }
        payload.setRiskLevel(riskLevel);

        String riskLabel = switch (riskLevel) {
            case "HIGH" -> "高";
            case "MEDIUM" -> "中";
            default -> "低";
        };
        StringBuilder riskReasonBuilder = new StringBuilder();
        if (stemiEvidence) {
            riskReasonBuilder.append("病历存在心电图ST段抬高及心肌损伤标志物异常，提示急性心肌缺血/心肌梗死高危可能；");
        }
        if (conflictSpan != null) {
            riskReasonBuilder.append("初步用药方案中检出与患者过敏史/不耐受史冲突的药物（").append(conflictQuote).append("），存在严重用药安全风险；");
        }
        if (riskReasonBuilder.length() == 0 && "MEDIUM".equals(riskLevel)) {
            riskReasonBuilder.append("病历提示部分生命体征、检验指标异常或心律改变，需结合辅助检查进一步明确病因；");
        }
        if (riskReasonBuilder.length() == 0) {
            riskReasonBuilder.append("当前病历未检出急性高危指标或明显用药冲突证据，病情相对平稳，建议常规随访观察。");
        }
        payload.setRiskReason(riskReasonBuilder.toString());

        // 8. 疑似诊断（依据特征词动态生成 1~3 个方向）
        payload.setDiagnoses(buildMockDiagnoses(raw, chiefComplaint.getEvidenceQuote(), stemiEvidence, usedSpans));

        // 9. 临床辅助建议
        payload.setSuggestions(buildMockSuggestions(raw, riskLevel, profileAllergy, conflictSpan != null));

        // 10. AI 语义质控项（携带冲突原文精确引用或书写完整性建议）
        List<AiAnalysisPayload.AiQcItem> qcItems = new ArrayList<>();
        if (conflictSpan != null) {
            AiAnalysisPayload.AiQcItem item = new AiAnalysisPayload.AiQcItem();
            item.setRuleCode("AI_ALLERGY_CONFLICT");
            item.setSeverity("HIGH");
            item.setTitle("疑似过敏/不耐受药物与拟用方案冲突");
            item.setDescription("患者过敏史提示「" + safeText(profileAllergy, allergyField.getValue())
                    + "」，但病历处理计划中包含「" + conflictQuote + "」。建议立即复核医嘱、停用相关可疑药物并由上级医师评估替代方案。");
            item.setEvidenceQuote(conflictQuote);
            qcItems.add(item);
        }
        AiAnalysisPayload.AiQcItem generalItem = new AiAnalysisPayload.AiQcItem();
        generalItem.setRuleCode("AI_QC_FOLLOWUP_PLAN");
        generalItem.setSeverity(riskLevel.equals("LOW") ? "LOW" : "MEDIUM");
        generalItem.setTitle("鉴别诊断依据与复查时间节点记录可进一步完善");
        generalItem.setDescription("建议病历中补充关键阴性鉴别症状、辅助检查的复查时间窗（如动态心电图/心肌酶谱复查间隔）及具体随访责任人，提升病历闭环完整性。");
        generalItem.setEvidenceQuote("");
        qcItems.add(generalItem);
        payload.setAiQcIssues(qcItems);

        // 11. 精炼病情摘要（保持去姓名边界与真实调用一致）
        String ageText = patient.getAge() != null ? patient.getAge() + "岁" : "";
        String genderText = toChineseGender(patient.getGender());
        String dept = record != null && StringUtils.hasText(record.getDepartment()) ? record.getDepartment() : "本院门诊/急诊";
        StringBuilder findings = new StringBuilder();
        for (AiAnalysisPayload.AbnormalIndicator ind : indicators) {
            if (findings.length() > 60) {
                break;
            }
            if (!findings.isEmpty()) {
                findings.append("；");
            }
            findings.append(ind.getName()).append("：").append(ind.getValue());
        }
        if (findings.isEmpty() && !symptoms.isEmpty()) {
            findings.append(symptoms.stream().map(AiAnalysisPayload.EvidenceField::getValue).limit(2).reduce((a, b) -> a + "、" + b).orElse(""));
        }
        String pastText = patient.getPastHistory() != null ? patient.getPastHistory() : "未特别注明";
        if (pastText.length() > 36) {
            pastText = pastText.substring(0, 36) + "…";
        }
        String summary = ageText + genderText + "患者，因「" + chiefComplaint.getValue() + "」就诊于" + dept
                + "。病历提示：" + (findings.isEmpty() ? "以主诉症状为主要表现，生命体征及辅助检查详见原文" : findings)
                + "。结合既往史（" + pastText + "）与过敏史（" + allergyField.getValue() + "）综合评估为" + riskLabel
                + "风险，建议结合辅助检查进一步明确诊断并注意用药安全。";
        payload.setSummary(summary);

        normalizePayload(payload);
        TextMatchUtil.fillEvidence(raw, payload);
        return payload;
    }

    /** 抽取主诉 EvidenceField（正则优先，首行兜底）。 */
    private AiAnalysisPayload.EvidenceField extractChiefComplaint(String raw, List<int[]> usedSpans) {
        AiAnalysisPayload.EvidenceField field = new AiAnalysisPayload.EvidenceField();
        Matcher m = CC_PATTERN.matcher(raw);
        if (m.find()) {
            int[] span = trimBounds(raw, m.start(1), m.end(1));
            if (span[1] - span[0] >= 2) {
                String quote = raw.substring(span[0], span[1]);
                field.setValue(quote);
                field.setEvidenceQuote(quote);
                usedSpans.add(span);
                return field;
            }
        }
        String trimmed = raw.trim();
        if (trimmed.length() >= 2) {
            String firstLine = trimmed.split("\\R")[0];
            int idx = raw.indexOf(firstLine);
            if (idx >= 0) {
                int[] span = trimBounds(raw, idx, idx + Math.min(firstLine.length(), 30));
                if (span[1] - span[0] >= 2) {
                    String quote = raw.substring(span[0], span[1]);
                    field.setValue(quote);
                    field.setEvidenceQuote(quote);
                    usedSpans.add(span);
                    return field;
                }
            }
        }
        field.setValue(StringUtils.hasText(trimmed) ? limitText(trimmed, 30) : "未提及");
        field.setEvidenceQuote("");
        return field;
    }

    /** 动态构造疑似诊断列表（1~3 条，引用原文真实片段且不重叠）。 */
    private List<AiAnalysisPayload.DiagnosisItem> buildMockDiagnoses(String raw, String ccQuote,
                                                                    boolean stemiEvidence, List<int[]> usedSpans) {
        List<AiAnalysisPayload.DiagnosisItem> list = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();

        boolean chestPainCardiac = stemiEvidence || hasUnnegatedOccurrence(raw, "胸痛")
                || (hasUnnegatedOccurrence(raw, "胸闷")
                    && (raw.contains("冠心病") || raw.contains("高血压") || !containsAny(raw, "咳嗽", "咳痰", "喘息", "哮喘")));
        if (chestPainCardiac) {
            String quote = findUnoccupiedRegexQuote(raw, usedSpans,
                    "V\\d(?:-V?\\d+)?导联ST段[^\\n，。；]{0,18}|ST段[^\\n，。；]{0,18}|胸骨后[^\\n，。；]{0,14}|胸痛[^\\n，。；]{0,10}");
            addDiagnosis(raw, list, names, stemiEvidence ? "急性ST段抬高型心肌梗死（疑似）" : "急性冠脉综合征（待排）",
                    stemiEvidence ? "HIGH" : "MEDIUM",
                    stemiEvidence
                            ? "患者主诉「" + ccQuote + "」，心电图提示ST段抬高且心肌损伤标志物升高，符合急性心肌梗死高危特征。"
                            : "患者存在胸痛/胸闷主诉，需优先排查急性冠脉综合征等心源性病因。",
                    StringUtils.hasText(quote) ? quote : ccQuote, usedSpans);
        }
        if (containsAny(raw, "早搏", "心律不齐", "窦性心动过速", "心悸", "心慌")) {
            String quote = findUnoccupiedRegexQuote(raw, usedSpans, "心电图示[^\\n。]{0,36}|窦性心动过速[^\\n。；]{0,16}|早搏|心悸[^\\n，。；]{0,10}");
            addDiagnosis(raw, list, names, "心律失常（窦性心动过速/房性早搏可能）", "MEDIUM",
                    "病历记录心律或心电图节律异常，需结合动态心电图明确心律失常类型及负荷。",
                    StringUtils.hasText(quote) ? quote : ccQuote, usedSpans);
        }
        if (containsAny(raw, "咳嗽", "咳痰", "喘息", "哮鸣音", "WBC")) {
            boolean asthma = raw.contains("哮喘") || raw.contains("哮鸣音");
            String quote = findUnoccupiedRegexQuote(raw, usedSpans, "咳嗽[^\\n。]{0,24}|WBC\\s*[\\d.]+[^\\n，。；]{0,15}|哮鸣音[^\\n。；]{0,10}");
            addDiagnosis(raw, list, names,
                    asthma ? "支气管哮喘急性发作合并呼吸道感染（疑似）" : "急性气管-支气管炎 / 肺部感染（待排）",
                    "MEDIUM",
                    "患者存在咳嗽、咳痰或喘息症状，炎症指标异常，需结合胸部影像与病原学检查明确诊断。",
                    StringUtils.hasText(quote) ? quote : ccQuote, usedSpans);
        }
        if (hasUnnegatedOccurrence(raw, "高血压")) {
            String quote = findUnoccupiedRegexQuote(raw, usedSpans, "BP\\s*1[4-9]\\d\\s*/\\s*\\d+|高血压病史\\d+年|高血压\\d+年");
            addDiagnosis(raw, list, names, "原发性高血压（血压控制欠佳可能）", "LOW",
                    "既往有高血压病史，当前血压测量值偏高，提示平素血压控制欠理想。",
                    StringUtils.hasText(quote) ? quote : ccQuote, usedSpans);
        }
        if (list.isEmpty()) {
            addDiagnosis(raw, list, names, "症状原因待查（建议专科进一步鉴别）", "LOW",
                    "现有病历记录未显示典型特异性高危表现，需结合体格检查与辅助检查进一步鉴别。",
                    ccQuote, usedSpans);
        }
        return list.size() > 3 ? new ArrayList<>(list.subList(0, 3)) : list;
    }

    private void addDiagnosis(String raw, List<AiAnalysisPayload.DiagnosisItem> list, Set<String> names, String name,
                              String confidence, String basis, String quote, List<int[]> usedSpans) {
        if (!names.add(name) || list.size() >= 3) {
            return;
        }
        AiAnalysisPayload.DiagnosisItem item = new AiAnalysisPayload.DiagnosisItem();
        item.setName(name);
        item.setConfidence(confidence);
        item.setBasis(basis);
        item.setEvidenceQuote(resolveNonOverlappingQuote(raw, quote, usedSpans));
        list.add(item);
    }

    /**
     * 为诊断项挑选一个不与已选片段重叠的真实原文引用（优先使用指定 quote 的未占用出现位置，否则另选空闲片段）。
     */
    private String resolveNonOverlappingQuote(String raw, String preferred, List<int[]> usedSpans) {
        if (StringUtils.hasText(preferred) && preferred.length() >= 2) {
            int from = 0;
            int idx;
            while ((idx = raw.indexOf(preferred, from)) >= 0) {
                if (!overlapsUsed(usedSpans, idx, idx + preferred.length())) {
                    usedSpans.add(new int[]{idx, idx + preferred.length()});
                    return preferred;
                }
                from = idx + 1;
            }
        }
        // 退而求其次：在原文剩余空闲区段中截取一段 6~30 字的真实片段
        for (int i = 0; i < raw.length(); i++) {
            if (overlapsUsed(usedSpans, i, i + 1)) {
                continue;
            }
            int e = i;
            while (e < raw.length() && e - i < 28 && !overlapsUsed(usedSpans, e, e + 1)
                    && raw.charAt(e) != '\n' && raw.charAt(e) != '。' && raw.charAt(e) != '；') {
                e++;
            }
            int[] span = trimBounds(raw, i, e);
            if (span[1] - span[0] >= 4 && !overlapsUsed(usedSpans, span[0], span[1])) {
                usedSpans.add(span);
                return raw.substring(span[0], span[1]);
            }
        }
        return "";
    }

    /** 构造检查、用药注意与随访建议列表。 */
    private AiAnalysisPayload.ClinicalSuggestions buildMockSuggestions(String raw, String riskLevel,
                                                                       String allergy, boolean hasConflict) {
        AiAnalysisPayload.ClinicalSuggestions suggestions = new AiAnalysisPayload.ClinicalSuggestions();
        List<String> exams = new ArrayList<>();
        if (containsAny(raw, "胸闷", "胸痛", "ST段", "肌钙蛋白", "心悸")) {
            exams.add("动态复查18导联心电图，持续床旁心电监护");
            exams.add("高敏肌钙蛋白（hs-cTnI/T）按0h、3h或6h时间点动态监测");
            exams.add("超声心动图评估左室射血分数及节段性室壁运动异常");
        }
        if (containsAny(raw, "咳嗽", "咳痰", "喘息", "WBC", "CRP")) {
            exams.add("复查血常规、C反应蛋白（CRP）及降钙素原（PCT）评估感染程度");
            exams.add("胸部正侧位X线或胸部CT检查明确肺部病变范围");
        }
        exams.add("完善肝肾功能、电解质、凝血功能及糖化血红蛋白基线检测");
        suggestions.setFurtherExams(exams.stream().limit(4).toList());

        List<String> meds = new ArrayList<>();
        String cleanAllergy = safeText(allergy, "");
        if (StringUtils.hasText(cleanAllergy) && !cleanAllergy.trim().startsWith("无")) {
            meds.add("【过敏警示】患者过敏史为：「" + cleanAllergy + "」，用药前请核对避免相关过敏/不耐受药物。");
        }
        if (hasConflict) {
            meds.add("【严重冲突警示】病历拟用方案与上述过敏/不耐受史存在冲突，请立即暂停该可疑用药并评估替代治疗方案及出血/过敏风险！");
        }
        meds.add("所有抗血小板、抗凝或抗菌药物的使用均须由执业医师评估禁忌证后决定，切勿自行增减剂量。");
        suggestions.setMedicationNotes(meds);

        List<String> followUp = new ArrayList<>();
        if ("HIGH".equals(riskLevel)) {
            followUp.add("属高危预警病历，建议立即由专科医师床旁评估，必要时启动急诊绿色通道或收住院进一步诊治。");
        } else if ("MEDIUM".equals(riskLevel)) {
            followUp.add("建议专科门诊随诊，1~2周内复查异常检验指标，动态评估病情变化。");
        } else {
            followUp.add("建议按常规门诊随访计划复查，注意记录症状变化及用药反应。");
        }
        followUp.add("向患者及家属充分告知病情风险，若出现胸痛加重、大汗淋漓、呼吸困难或晕厥等表现立即急诊就医。");
        suggestions.setFollowUp(followUp);
        return suggestions;
    }

    /** 检测拟用药语境是否与患者过敏药冲突，返回冲突原文区间。 */
    private int[] detectMedicationConflict(String raw, Set<String> allergens) {
        if (allergens.isEmpty()) {
            return null;
        }
        Matcher m = MED_PLAN_PATTERN.matcher(raw);
        while (m.find()) {
            int lineStart = Math.max(0, raw.lastIndexOf('\n', m.start()) + 1);
            String prefix = raw.substring(lineStart, m.end());
            // 排除过敏史描述段落本身（如“过敏史：青霉素过敏…”）
            if (prefix.contains("过敏史") && !prefix.contains("拟予") && !prefix.contains("拟用")) {
                continue;
            }
            String seg = raw.substring(m.start(), m.end());
            if (seg.contains("禁用") || seg.contains("避免") || seg.contains("停用")) {
                continue;
            }
            for (String drug : allergens) {
                int idx = seg.indexOf(drug);
                if (idx >= 0) {
                    int[] span = trimBounds(raw, m.start(), m.start() + Math.min(seg.length(), idx + drug.length() + 6));
                    if (span[1] - span[0] >= 2) {
                        return span;
                    }
                }
            }
        }
        return null;
    }

    /** 从患者过敏史与原文过敏史段落提取高敏药物词。 */
    private Set<String> extractAllergenKeywords(String profileAllergy, String raw) {
        Set<String> result = new LinkedHashSet<>();
        StringBuilder source = new StringBuilder();
        if (StringUtils.hasText(profileAllergy) && !profileAllergy.trim().startsWith("无")) {
            source.append(profileAllergy).append(' ');
        }
        Matcher m = ALLERGY_PATTERN.matcher(raw);
        if (m.find()) {
            String seg = m.group(1);
            if (!seg.trim().startsWith("无")) {
                source.append(seg);
            }
        }
        for (String drug : ALLERGEN_DRUGS) {
            if (source.toString().contains(drug)) {
                result.add(drug);
            }
        }
        return result;
    }

    /** 查找尚未被占用区间的正则命中子串。 */
    private String findUnoccupiedRegexQuote(String raw, List<int[]> usedSpans, String regex) {
        Matcher m = Pattern.compile(regex).matcher(raw);
        while (m.find()) {
            int[] span = trimBounds(raw, m.start(), m.end());
            if (span[1] - span[0] >= 2 && !overlapsUsed(usedSpans, span[0], span[1])) {
                String quote = raw.substring(span[0], span[1]);
                usedSpans.add(span);
                return quote;
            }
        }
        return "";
    }

    /** 判断匹配到的生命体征数值是否确实属于异常（避免将正常体温/血压列为异常指标）。 */
    private boolean isAbnormalValue(String indicatorName, String quote) {
        try {
            switch (indicatorName) {
                case "血压" -> {
                    Matcher m = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)").matcher(quote);
                    if (m.find()) {
                        int sys = Integer.parseInt(m.group(1));
                        int dia = Integer.parseInt(m.group(2));
                        return sys >= 140 || dia >= 90;
                    }
                    return true;
                }
                case "体温" -> {
                    Matcher m = Pattern.compile("\\d{2}(?:\\.\\d+)?").matcher(quote);
                    if (m.find()) {
                        double t = Double.parseDouble(m.group());
                        return t >= 37.3 || t < 36.0;
                    }
                    return false;
                }
                case "脉搏/心率" -> {
                    Matcher m = Pattern.compile("\\d+").matcher(quote);
                    if (m.find()) {
                        int hr = Integer.parseInt(m.group());
                        return hr > 100 || hr < 60;
                    }
                    return true;
                }
                default -> {
                    return true;
                }
            }
        } catch (NumberFormatException e) {
            return true;
        }
    }

    /** 判断关键词是否以非否定语境出现（排除“无胸痛”“否认高血压”等表述）。 */
    private boolean hasUnnegatedOccurrence(String raw, String keyword) {
        int from = 0;
        int idx;
        while ((idx = raw.indexOf(keyword, from)) >= 0) {
            if (!isNegatedContext(raw, idx)) {
                return true;
            }
            from = idx + keyword.length();
        }
        return false;
    }

    /** 判断位置前文是否存在否定词（无、否认、未等）。 */
    private boolean isNegatedContext(String raw, int pos) {
        String prefix = raw.substring(Math.max(0, pos - 6), pos);
        return prefix.endsWith("无") || prefix.contains("否认") || prefix.endsWith("未") || prefix.endsWith("不伴");
    }

    /** 围绕关键词扩展上下文并限制在标点前边界，返回真实原文区间 [s, e)。 */
    private int[] extractAround(String raw, int ms, int me, int leftBudget, int rightBudget) {
        int lineStart = raw.lastIndexOf('\n', Math.max(0, ms - 1)) + 1;
        int s = Math.max(lineStart, ms - leftBudget);
        String leftWindow = raw.substring(s, ms);
        int lastPunct = lastIndexOfAny(leftWindow, "，。；：、");
        if (lastPunct >= 0) {
            s = s + lastPunct + 1;
        }
        int lineEndIdx = raw.indexOf('\n', me);
        int lineEnd = lineEndIdx < 0 ? raw.length() : lineEndIdx;
        int e = Math.min(lineEnd, me + rightBudget);
        String rightWindow = raw.substring(me, e);
        int firstPunct = indexOfAny(rightWindow, "，。；");
        if (firstPunct >= 0) {
            e = me + firstPunct;
        }
        int[] bounds = trimBounds(raw, s, e);
        // 避免左边界截断在“夜间/今晨/5时”等词中间导致首字残缺
        while (bounds[1] - bounds[0] > 2 && "间晨晚夜时分".indexOf(raw.charAt(bounds[0])) >= 0) {
            bounds[0]++;
        }
        return bounds;
    }

    /** 判断候选区间是否与已占用区间重叠。 */
    private boolean overlapsUsed(List<int[]> usedSpans, int s, int e) {
        for (int[] used : usedSpans) {
            if (s < used[1] && used[0] < e) {
                return true;
            }
        }
        return false;
    }

    /** 去除区间两端空白与标点，确保返回精确干净的原文子串。 */
    private static int[] trimBounds(String raw, int s, int e) {
        while (s < e && isTrimChar(raw.charAt(s), true)) {
            s++;
        }
        while (e > s && isTrimChar(raw.charAt(e - 1), false)) {
            e--;
        }
        return new int[]{s, e};
    }

    private static boolean isTrimChar(char c, boolean leading) {
        if (Character.isWhitespace(c) || c == '\u3000') {
            return true;
        }
        return leading ? "，：；、".indexOf(c) >= 0 : "。，；、".indexOf(c) >= 0;
    }

    private static int lastIndexOfAny(String s, String chars) {
        for (int i = s.length() - 1; i >= 0; i--) {
            if (chars.indexOf(s.charAt(i)) >= 0) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOfAny(String s, String chars) {
        for (int i = 0; i < s.length(); i++) {
            if (chars.indexOf(s.charAt(i)) >= 0) {
                return i;
            }
        }
        return -1;
    }

    /** 构造 Mock 多轮问答回复（根据提问意图 + system 上下文真实文本动态拼装）。 */
    private String buildMockChatReply(List<Map<String, String>> messages) {
        String systemContext = "";
        String question = "";
        if (messages != null) {
            for (Map<String, String> m : messages) {
                if ("system".equals(m.get("role")) && StringUtils.hasText(m.get("content"))) {
                    systemContext = m.get("content");
                }
                if ("user".equals(m.get("role")) && StringUtils.hasText(m.get("content"))) {
                    question = m.get("content").trim();
                }
            }
        }
        String allergy = extractLineValue(systemContext, "过敏史") ;
        String rawPart = "";
        int marker = systemContext.indexOf("【病历原文】");
        if (marker >= 0) {
            rawPart = systemContext.substring(marker + "【病历原文】".length()).trim();
        }
        String cc = extractLineValue(rawPart, "主诉");
        String past = extractLineValue(systemContext, "既往史");
        StringBuilder sb = new StringBuilder();

        if (containsAny(question, "禁忌", "用药", "风险", "阿司匹林", "青霉素", "过敏")) {
            sb.append("**一、过敏史与用药安全排查（基于当前病历与患者档案）**\n\n");
            sb.append("- **档案过敏史**：").append(allergy).append("\n");
            if (allergy.contains("青霉素")) {
                sb.append("- **青霉素类警示**：患者明确青霉素过敏，临床应避免使用青霉素钠、阿莫西林、氨苄西林等青霉素类制剂；如确需使用β-内酰胺类抗生素，须由医师评估交叉过敏风险并严格按规范皮试/监护。\n");
            }
            if (allergy.contains("阿司匹林") || rawPart.contains("阿司匹林")) {
                sb.append("- **阿司匹林不耐受/出血风险**：病历提及「").append(extractAroundPhrase(rawPart, "阿司匹林", 20)).append("」。拟用抗血小板方案与既往阿司匹林不耐受/消化道出血史存在冲突风险，建议立即由心内科与消化科共同评估替代抗栓策略（不可自行换药），并评估联用质子泵抑制剂（PPI）保护胃黏膜。\n");
            }
            sb.append("- **监测要点**：用药期间密切观察皮疹、喉头水肿、喘息等过敏征象；使用抗栓药物者监测血常规、便潜血及有无黑便、牙龈出血等出血倾向。\n\n");
            sb.append("**二、处理建议**：核对所有临时与长期医嘱，在病历中醒目标注过敏禁忌标识，并向患者交代切勿自行服用含相关成分的复方感冒药或止痛药。");
        } else if (containsAny(question, "指标", "异常", "检查", "化验")) {
            sb.append("**本份病历重点异常指标及临床意义总结**\n\n");
            boolean found = false;
            for (String[] rule : INDICATOR_RULES) {
                Matcher m = Pattern.compile(rule[1]).matcher(rawPart);
                if (m.find()) {
                    found = true;
                    sb.append("- **").append(rule[0]).append("**：`").append(m.group()).append("` — ").append(rule[2]).append("\n");
                }
            }
            if (!found) {
                sb.append("- 原文未检索到标准格式的量化检验指标，摘录关键查体与检查描述：「").append(limitText(rawPart.replace('\n', ' '), 120)).append("」。\n");
            }
            sb.append("\n**建议**：重点关注上述指标的动态变化趋势（单次结果需结合临床表现判读），按医嘱复查并留存对比记录。");
        } else if (containsAny(question, "随访", "宣教", "出院", "沟通", "家属")) {
            sb.append("**患者随访与日常宣教要点（草稿）**\n\n");
            sb.append("1. **复诊安排**：建议出院/就诊后按医嘱定期专科门诊复诊（一般1~2周首次复查，稳定后遵医嘱延长），携带完整病历与检查报告。\n");
            sb.append("2. **指标监测**：针对目前主要问题（").append(limitText(cc, 30)).append("）定期监测血压、心率及相应检验指标，记录数值变化供医生参考。\n");
            sb.append("3. **用药安全与依从性**：严格遵医嘱服药，切勿自行停药或加量；牢记患者过敏史「").append(allergy).append("」，就诊或购药时主动告知医生与药师。\n");
            sb.append("4. **生活方式**：保持低盐低脂清淡饮食，戒烟限酒，规律作息；血糖偏高者注意控制碳水化合物摄入并监测血糖。\n");
            sb.append("5. **危险信号识别**：如出现胸痛/胸闷突然加重且持续不缓解、大汗淋漓、明显呼吸困难、晕厥，或黑便、呕血等情况，请立即拨打120或前往急诊。\n");
        } else {
            sb.append("针对您关注的问题「").append(limitText(question, 60)).append("」，结合当前病历与患者档案（Mock 演示回答）核心信息如下：\n\n");
            sb.append("- **主诉与病情概况**：患者本次主要因「").append(cc).append("」就诊，病历现病史要点：")
                    .append(limitText(extractLineValue(rawPart, "现病史"), 120)).append("。\n");
            sb.append("- **相关背景与风险因素**：既往史提示「").append(past).append("」，过敏史为「").append(allergy).append("」，制定诊疗与随访方案时需统筹考虑上述基础疾病与过敏禁忌。\n");
            String planLine = extractLineValue(rawPart, "初步计划");
            if ("原文未明确单列".equals(planLine)) {
                planLine = extractLineValue(rawPart, "初步处理");
            }
            if (!"原文未明确单列".equals(planLine)) {
                sb.append("- **当前处理计划对照**：病历记录「").append(planLine).append("」，建议结合最新辅助检查与患者过敏史评估执行安全性。\n");
            }
            sb.append("- **追问建议**：如需进一步明确具体风险点，可继续询问“排查用药禁忌”或“总结重点异常指标”，我将针对该病历原文逐项分析。");
        }
        return sb.toString().replace("**", "").replace("`", "") + CHAT_DISCLAIMER;
    }

    /** 从多行文本中提取指定前缀字段所在行的值（优先严格行首字段名匹配，避免误命中提示词说明行）。 */
    private String extractLineValue(String text, String prefixKeyword) {
        if (!StringUtils.hasText(text)) {
            return "未提及";
        }
        String[] lines = text.split("\\R");
        // 第一轮：严格匹配“字段名：值”或“字段名:值”的行首格式
        for (String line : lines) {
            String t = line.trim().replaceFirst("^[-*\\s]+", "");
            if (t.startsWith(prefixKeyword) && t.length() > prefixKeyword.length()) {
                char sep = t.charAt(prefixKeyword.length());
                if (sep == '：' || sep == ':') {
                    String value = t.substring(prefixKeyword.length() + 1).trim();
                    value = stripTrailingPunct(value);
                    if (StringUtils.hasText(value)) {
                        return value;
                    }
                }
            }
        }
        // 第二轮：兜底包含匹配（要求含冒号分隔符，避免整行说明文字被当成值）
        for (String line : lines) {
            String t = line.trim();
            if (t.contains(prefixKeyword)) {
                int colon = t.indexOf('：') >= 0 ? t.indexOf('：') : t.indexOf(':');
                if (colon >= 0) {
                    String value = stripTrailingPunct(t.substring(colon + 1).trim());
                    if (StringUtils.hasText(value)) {
                        return value;
                    }
                }
            }
        }
        return "原文未明确单列";
    }

    /** 去除字段值末尾多余句号、分号或 Markdown 强调符。 */
    private String stripTrailingPunct(String value) {
        String v = value.replace("**", "").trim();
        while (v.endsWith("。") || v.endsWith("；") || v.endsWith(";")) {
            v = v.substring(0, v.length() - 1).trim();
        }
        return v;
    }

    /** 提取包含指定关键词的一段原文短语。 */
    private String extractAroundPhrase(String raw, String keyword, int radius) {
        int idx = raw.indexOf(keyword);
        if (idx < 0) {
            return keyword;
        }
        int[] span = extractAround(raw, idx, idx + keyword.length(), radius, radius);
        return span[1] > span[0] ? raw.substring(span[0], span[1]) : keyword;
    }

    private static String normalizeLevel(String value, Set<String> allowed, String fallback) {
        if (!StringUtils.hasText(value)) {
            return fallback;
        }
        String upper = value.trim().toUpperCase(Locale.ROOT);
        return allowed.contains(upper) ? upper : fallback;
    }

    private static AiAnalysisPayload.EvidenceField defaultEvidenceField(String value) {
        AiAnalysisPayload.EvidenceField field = new AiAnalysisPayload.EvidenceField();
        field.setValue(value);
        field.setEvidenceQuote("");
        return field;
    }

    private static String limitText(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    private static String safeText(String text, String fallback) {
        return StringUtils.hasText(text) ? text : fallback;
    }

    private static boolean containsAny(String text, String... keywords) {
        if (text == null) {
            return false;
        }
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static String toChineseGender(String gender) {
        if (gender == null) {
            return "未知";
        }
        switch (gender.trim().toUpperCase(Locale.ROOT)) {
            case "MALE":
                return "男";
            case "FEMALE":
                return "女";
            default:
                return gender;
        }
    }

    private static String translateVisitType(String visitType) {
        if (visitType == null) {
            return "未注明";
        }
        return switch (visitType) {
            case "OUTPATIENT" -> "门诊";
            case "INPATIENT" -> "住院";
            case "EMERGENCY" -> "急诊";
            default -> visitType;
        };
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String toJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            return "{\"summary\":\"Mock analysis completed\"}";
        }
    }
}
