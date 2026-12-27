# 基于 Spring Boot + DeepSeek 的智能病历分析系统 —— DeepSeek 智能分析设计说明书

> **文档版本**：v1.0  
> **归属模块**：成员 C（DeepSeek 调用、原文溯源、问答）+ 成员 D（确定性病历质控规则引擎）  
> **配套提示词文件**：`prompts/medical-analysis-v1.txt`

---

## 1. DeepSeek API 调用规范

### 1.1 请求协议与配置项 (`application.yml`)
DeepSeek 官方完全兼容 OpenAI Chat Completions 协议，后端使用 Spring Boot 3 内置 `RestClient` 调用：
- **Endpoint**：`POST https://api.deepseek.com/chat/completions`
- **Model**：`deepseek-chat`
- **关键参数**：
  - `temperature`: `0.2`（医疗分析需要高确定性与低幻觉）
  - `response_format`: `{ "type": "json_object" }`（强制模型输出合法 JSON）
  - `max_tokens`: `2500`
  - 连接超时 `10s`，读取超时 `60s`
- **配置项 (`DeepSeekProperties`)**：
```yaml
deepseek:
  base-url: https://api.deepseek.com
  api-key: ${DEEPSEEK_API_KEY:}
  model: deepseek-chat
  timeout-seconds: 60
  mock-enabled: ${DEEPSEEK_MOCK_ENABLED:false}
```

### 1.2 输入消息构造模板与隐私边界（`ModelInputBuilder`）
- **模型覆盖优先级（分析、问答、预览统一通过 `AiModelConfigResolver` 解析）**：
  1. 启用 Prompt 模板配置的 `model_name`（来源：`TEMPLATE`）
  2. 环境变量 `DEEPSEEK_MODEL` / `deepseek.model`（来源：`ENV`）
  3. 内置默认 `deepseek-chat`（来源：`DEFAULT`）
- **System Message**：读取 `prompt_template` 表中默认启用的 `system_prompt`（同步维护在 `prompts/medical-analysis-v1.txt`）。
- **脱敏边界**：分析与多轮问答共用 `ModelInputBuilder`，结构化上下文彻底移除患者姓名字段，并对自由文本（过敏史、既往史、标题、病历原文、历史对话与提问）自动脱敏姓名、身份证号、手机号、标注电话与邮箱。可通过 `GET /api/versions/{versionId}/model-input-preview` 查看实际发送预览。
- **User Message 模板**：
```text
请分析以下临床病历，并严格按要求输出 JSON：

【患者基础档案】
- 患者标识：匿名病例（已去姓名）
- 性别：{patient.gender}
- 年龄：{patient.age}岁
- 档案过敏史：{redacted(patient.allergyHistory)}
- 档案既往史：{redacted(patient.pastHistory)}

【本次就诊信息】
- 就诊科室：{record.department}
- 就诊类型：{record.visitType}
- 就诊日期：{record.visitDate}
- 病历标题：{redacted(record.title)}

【病历原文开始】
{redacted(version.rawContent)}
【病历原文结束】
```

---

## 2. 输出 JSON Schema 与 Java 数据结构契约

### 2.1 期望 DeepSeek 输出的 JSON Schema
```json
{
  "riskLevel": "LOW | MEDIUM | HIGH",
  "riskReason": "一句话说明风险判定依据（不超过200字）",
  "summary": "100~200字精炼病情摘要",
  "structured": {
    "chiefComplaint": {
      "value": "主诉内容",
      "evidenceQuote": "逐字摘自病历原文的片段"
    },
    "symptoms": [
      { "value": "症状描述", "evidenceQuote": "原文片段" }
    ],
    "pastHistory": [
      { "value": "既往史描述", "evidenceQuote": "原文片段" }
    ],
    "allergyHistory": {
      "value": "过敏史描述（若无填'未提及'）",
      "evidenceQuote": "原文片段"
    },
    "abnormalIndicators": [
      {
        "name": "指标/检查名称",
        "value": "异常数值或表现",
        "interpretation": "临床意义简述",
        "evidenceQuote": "原文片段"
      }
    ]
  },
  "diagnoses": [
    {
      "name": "疑似诊断名称",
      "confidence": "HIGH | MEDIUM | LOW",
      "basis": "核心诊断依据",
      "evidenceQuote": "原文片段"
    }
  ],
  "suggestions": {
    "furtherExams": ["建议完善的检查项目"],
    "medicationNotes": ["用药注意事项与禁忌提醒"],
    "followUp": ["随访与处置建议"]
  },
  "aiQcIssues": [
    {
      "ruleCode": "AI_QC_GENERAL",
      "severity": "HIGH | MEDIUM | LOW",
      "title": "发现的病历语义或临床逻辑问题标题",
      "description": "具体缺陷说明及修改建议",
      "evidenceQuote": "关联原文片段（缺项类留空字符串）"
    }
  ]
}
```

### 2.2 Java 对应 DTO 结构 (`com.medai.dto.analysis.AiAnalysisPayload`)
```java
@Data
public class AiAnalysisPayload {
    private String riskLevel;         // LOW / MEDIUM / HIGH
    private String riskReason;
    private String summary;
    private StructuredInfo structured;
    private List<DiagnosisItem> diagnoses;
    private ClinicalSuggestions suggestions;
    private List<AiQcItem> aiQcIssues;

    @Data
    public static class EvidenceField {
        private String value;
        private String evidenceQuote;
        // 以下 3 个字段由服务端 EvidenceMatcher 填充，不要求模型返回
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED"; // EXACT / FUZZY / UNMATCHED
    }

    @Data
    public static class AbnormalIndicator {
        private String name;
        private String value;
        private String interpretation;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED";
    }

    @Data
    public static class StructuredInfo {
        private EvidenceField chiefComplaint;
        private List<EvidenceField> symptoms;
        private List<EvidenceField> pastHistory;
        private EvidenceField allergyHistory;
        private List<AbnormalIndicator> abnormalIndicators;
    }

    @Data
    public static class DiagnosisItem {
        private String name;
        private String confidence;    // HIGH / MEDIUM / LOW
        private String basis;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED";
    }

    @Data
    public static class ClinicalSuggestions {
        private List<String> furtherExams;
        private List<String> medicationNotes;
        private List<String> followUp;
    }

    @Data
    public static class AiQcItem {
        private String ruleCode;
        private String severity;
        private String title;
        private String description;
        private String evidenceQuote;
        private Integer startOffset = -1;
        private Integer endOffset = -1;
        private String matchStatus = "UNMATCHED";
    }
}
```

---

## 3. 原文引用定位与错误引用防幻觉算法 (`TextMatchUtil`)

大模型直接输出字符下标极易出错，因此**绝对不让模型返回偏移量**，只要求模型逐字摘抄 `evidenceQuote`，由服务端在 `rawContent` 上通过三级策略计算精确区间 `[startOffset, endOffset)`：

### 3.1 三级匹配流程
1. **空白/空引用拦截**：若 `evidenceQuote == null` 或 `trim().length() < 2`，直接标记 `startOffset = -1, endOffset = -1, matchStatus = "UNMATCHED"`。
2. **第一级 —— 精确子串匹配 (`EXACT`)**：
   - 执行 `int idx = rawContent.indexOf(quote.trim())`。
   - 命中则直接返回 `[idx, idx + quote.trim().length(), "EXACT"]`。
3. **第二级 —— 归一化容错匹配 (`FUZZY`)**：
   - 解决大模型偶尔将中文逗号/冒号/空格微调的问题。
   - 对 `rawContent` 建立“归一化字符串 → 原始下标数组 `int[] origIndexMap`”映射（跳过空白符与中英文标点，全角转半角，英文转小写）。
   - 对 `quote` 做同样归一化后在归一化文本中执行 `indexOf`。
   - 若命中 `[normStart, normEnd)`，通过 `origIndexMap` 精确反查回原始文本的 `[origIndexMap[normStart], origIndexMap[normEnd - 1] + 1)`，标记 `matchStatus = "FUZZY"`。
4. **第三级 —— 幻觉/错误引用兜底 (`UNMATCHED`)**：
   - 若前两级均未命中（说明模型自行改写或编造了引用），**绝不强行乱高亮**！
   - 统一置 `startOffset = -1, endOffset = -1, matchStatus = "UNMATCHED"`，前端自动渲染灰色标签“未定位到原文（请人工核实）”，将其转化为系统严谨性的答辩亮点！

---

## 4. 病历质控规则引擎（成员 D 实现，`QcRuleEngine`）

采用**“确定性规则引擎 + DeepSeek 语义质控”**双保险模式：

### 4.1 6 条内置确定性规则（`issue_source = 'RULE'`）

| 规则编码 | 严重度 | 扣分 | 触发条件（基于 `rawContent` + `patientInfo`） |
| :--- | :---: | :---: | :--- |
| `QC_CONTENT_TOO_SHORT` | `HIGH` | -20 | `rawContent` 去除空白后少于 40 字，病历内容过于简略 |
| `QC_MISSING_CHIEF_COMPLAINT` | `HIGH` | -15 | 原文不包含“主诉”关键词且结构化主诉为空 |
| `QC_MISSING_ALLERGY_RECORD` | `MEDIUM` | -10 | 原文未出现“过敏”字样（未明确记录有/无药物过敏史） |
| `QC_MISSING_VITAL_SIGNS` | `MEDIUM` | -10 | 原文缺少基本生命体征记录（未同时出现体温/血压/心率/BP/HR/T/P 等任一标识） |
| `QC_ALLERGY_CONFLICT` | `HIGH` | -25 | 从患者 `allergyHistory` 提取高敏药物关键词（如“青霉素”“阿司匹林”“头孢”“磺胺”“布洛芬”），在病历的“初步计划/处理/用药/拟予”段落中检测到同一药物词（自动高亮冲突片段！） |
| `QC_HIGH_RISK_NO_FOLLOWUP` | `LOW` | -5 | 当 `riskLevel == HIGH` 时，原文未包含“监护/转诊/告知/随访/急诊/复查”等处置关键词 |

### 4.2 合并去重与质控总分计算公式
1. 运行 6 条确定性规则生成 `ruleIssues`，再并入 `aiPayload.getAiQcIssues()`（对 AI 质控项同样跑 `TextMatchUtil` 定位，且按 `title` 相似度避免与规则项重复）。
2. **质控评分计算**：满分 `100` 分，按严重度扣分：
   - 每条 `HIGH` 扣 `15` 分（过敏冲突特例扣 `25` 分）
   - 每条 `MEDIUM` 扣 `8` 分
   - 每条 `LOW` 扣 `4` 分
   - 最终得分：`Math.max(0, 100 - totalDeduction)`。

---

## 5. 异常响应处理与离线 Mock 降级设计

### 5.1 响应清洗与校验流程
1. 去除模型偶尔多输出的前后 ```` ```json ```` / ```` ``` ```` 标记，提取首尾 `{ ... }` 之间内容。
2. 使用 Jackson `ObjectMapper` 反序列化为 `AiAnalysisPayload`；关闭 `FAIL_ON_UNKNOWN_PROPERTIES`。
3. 必填字段校验：`riskLevel` **严格校验**，缺失、空白或不在 `{LOW, MEDIUM, HIGH}` 中一律抛 `BusinessException(502, "AI返回风险等级缺失或非法（仅允许 LOW/MEDIUM/HIGH），请重试")`（严禁静默归为 `MEDIUM` 污染风险统计）；`summary` 为空则抛 `BusinessException(502, "AI返回内容缺失关键摘要，请重试")`。
4. 异常映射：
   - `ResourceAccessException` / `SocketTimeoutException` → 病历状态回滚 `FAILED`，抛 `504: DeepSeek 响应超时，请稍后重试`；
   - HTTP 401/402/429/5xx → 状态回滚 `FAILED`，抛 `502: DeepSeek 接口调用失败，请检查 API Key 或额度`。

### 5.2 高仿真 Mock 演示模式 (`deepseek.mock-enabled=true`)
- 并非返回写死的假文本，而是**基于传入的 `version.rawContent` 动态截取首句作为主诉、正则探测常见指标/过敏词**，构造一份结构完整且 `evidenceQuote` **100% 能在当前原文精确高亮命中**的 `AiAnalysisPayload`，并将 `analysis_report.source` 标记为 `MOCK`，确保任意测试病历在断网现场演示都丝滑真实！

---

## 6. AI 效果评价方法（写入实习报告与答辩 PPT）

在测试阶段选取 **10 份典型脱敏病历**（覆盖心血管、呼吸、消化等科室及故意构造的缺项/过敏冲突病历），从以下 4 个量化指标评估系统效果：
1. **JSON 结构化解析成功率**：`成功解析次数 / 总调用次数`（目标 ≥ 98%）。
2. **原文引用溯源命中率**：`(EXACT + FUZZY 数量) / 非空引用总数`（目标 ≥ 85%，并统计未命中项是否被安全拦截）。
3. **关键质控缺陷检出率（召回率）**：对人工植入的 6 类书写/过敏冲突缺陷的检出比例（规则引擎保底 100% 检出确定性缺陷）。
4. **端到端平均响应耗时**：记录 `analysis_report.duration_ms` 均值（DeepSeek 实测通常在 2.5s ~ 8s）。
