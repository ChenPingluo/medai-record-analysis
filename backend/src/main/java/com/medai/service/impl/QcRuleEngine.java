package com.medai.service.impl;

import com.medai.common.util.TextMatchUtil;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.QcIssue;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 确定性病历质控规则引擎（成员 D，docs/07 §4.1 六条内置规则）。
 *
 * <p>纯内存无状态组件，不依赖任何 Mapper 或 Spring Bean，便于独立单元测试（UT-07）。
 * 所有产出问题的 issueSource 固定为 RULE、handleStatus 初始为 OPEN。</p>
 */
@Component
public class QcRuleEngine {

    /** 病历去空白后最小字数阈值 */
    static final int MIN_CONTENT_LENGTH = 40;

    /** 高敏药物关键词库（顺序即优先匹配顺序，长词优先避免子串截断） */
    private static final List<String> DRUG_KEYWORDS = List.of(
            "左氧氟沙星", "阿莫西林", "布洛芬", "阿司匹林", "甲硝唑", "氯霉素",
            "链霉素", "红霉素", "青霉素", "碘造影剂", "磺胺", "头孢"
    );

    /** 用药 / 处理计划语境意图词（出现其一才认为是在下达诊疗计划） */
    private static final List<String> PLAN_INTENT_KEYWORDS = List.of(
            "拟", "予", "给予", "口服", "静滴", "静脉", "肌注", "医嘱", "处方",
            "用药", "治疗方案", "治疗计划", "初步计划", "处置", "处理", "予以", "建议服用"
    );

    /** 纯既往史/过敏史标记词（与计划意图词组合用于排除既往不良反应陈述句） */
    private static final List<String> HISTORY_MARKERS = List.of("既往", "过敏史", "曾", "过敏");

    /** 既往史句中也代表当前计划动作的强意图词 */
    private static final List<String> STRONG_PLAN_MARKERS = List.of("拟", "医嘱", "处方", "计划", "处理", "予以", "给予");

    /** 高危处置与随访交代关键词集合 */
    private static final List<String> FOLLOWUP_KEYWORDS = List.of("监护", "转诊", "告知", "随访", "急诊", "复查");

    /** 生命体征数值型标识正则：T/P/BP/HR 后紧跟数值（前后不为英文字母，避免误伤 PCI/PPI 等缩写） */
    private static final Pattern VITAL_ABBR_PATTERN =
            Pattern.compile("(?<![A-Za-z])(?:BP|HR|T|P|bp|hr)\\s*[:：]?\\s*\\d+(?:\\.\\d+)?");

    /** 血压数值格式正则：如 168/98 mmHg */
    private static final Pattern BP_VALUE_PATTERN =
            Pattern.compile("\\d{2,3}\\s*/\\s*\\d{2,3}\\s*(?:mmHg|mmhg|毫米汞柱)?");

    /** 片段切分正则：按句号、换行、分号切分句子 */
    private static final Pattern SEGMENT_SPLIT_PATTERN = Pattern.compile("[。\\n\\r；;]");

    /**
     * 基于病历版本实体执行全部 6 条确定性规则。
     *
     * @param patient   患者基础档案（含过敏史，可为 null）
     * @param version   病历版本实体（含 rawContent，可为 null）
     * @param aiPayload AI 结构化分析载荷（可为 null）
     * @return 规则检出的质控问题列表（未持久化，不含 reportId/recordId/versionId）
     */
    public List<QcIssue> evaluate(PatientInfo patient, MedicalRecordVersion version, AiAnalysisPayload aiPayload) {
        return evaluate(patient, version == null ? null : version.getRawContent(), aiPayload);
    }

    /**
     * 基于病历原文字符串执行全部 6 条确定性规则（单元测试可直接传入字符串）。
     *
     * @param patient    患者基础档案（含过敏史，可为 null）
     * @param rawContent 病历原文（可为 null）
     * @param aiPayload  AI 结构化分析载荷（可为 null）
     * @return 按规则顺序排列的质控问题列表，每条规则至多产出 0 或 1 条问题
     */
    public List<QcIssue> evaluate(PatientInfo patient, String rawContent, AiAnalysisPayload aiPayload) {
        List<QcIssue> issues = new ArrayList<>();
        String raw = rawContent == null ? "" : rawContent;

        QcIssue tooShort = checkContentTooShort(raw);
        if (tooShort != null) {
            issues.add(tooShort);
        }
        QcIssue missingCc = checkMissingChiefComplaint(raw, aiPayload);
        if (missingCc != null) {
            issues.add(missingCc);
        }
        QcIssue missingAllergy = checkMissingAllergyRecord(raw);
        if (missingAllergy != null) {
            issues.add(missingAllergy);
        }
        QcIssue missingVital = checkMissingVitalSigns(raw);
        if (missingVital != null) {
            issues.add(missingVital);
        }
        QcIssue allergyConflict = checkAllergyConflict(patient, raw);
        if (allergyConflict != null) {
            issues.add(allergyConflict);
        }
        QcIssue highNoFollowUp = checkHighRiskNoFollowUp(raw, aiPayload);
        if (highNoFollowUp != null) {
            issues.add(highNoFollowUp);
        }
        return issues;
    }

    /**
     * 规则 1：QC_CONTENT_TOO_SHORT（HIGH）——原文去空白后少于 40 字。
     */
    private QcIssue checkContentTooShort(String raw) {
        long nonWhitespaceLen = raw.replaceAll("\\s+", "").length();
        if (nonWhitespaceLen >= MIN_CONTENT_LENGTH) {
            return null;
        }
        return buildRuleIssue("QC_CONTENT_TOO_SHORT", "HIGH", "病历内容过于简略",
                "病历原文去除空白后仅 " + nonWhitespaceLen + " 字（少于40字），内容过于简略，无法支撑临床诊断与质控判断，"
                        + "建议补充完整的主诉、现病史、既往史、过敏史、体格检查及辅助检查结果。");
    }

    /**
     * 规则 2：QC_MISSING_CHIEF_COMPLAINT（HIGH）——原文不含“主诉”且结构化主诉为空，二者同时满足。
     */
    private QcIssue checkMissingChiefComplaint(String raw, AiAnalysisPayload aiPayload) {
        if (raw.contains("主诉")) {
            return null;
        }
        if (!isChiefComplaintEmpty(aiPayload)) {
            return null;
        }
        return buildRuleIssue("QC_MISSING_CHIEF_COMPLAINT", "HIGH", "病历缺少主诉记录",
                "原文未包含“主诉”关键词且智能提取的结构化主诉为空。主诉是病历书写的核心要素，"
                        + "建议补充患者本次就诊的主要症状、部位及持续时间。");
    }

    /** 判断结构化主诉是否为空或未提及。 */
    private boolean isChiefComplaintEmpty(AiAnalysisPayload aiPayload) {
        if (aiPayload == null || aiPayload.getStructured() == null
                || aiPayload.getStructured().getChiefComplaint() == null) {
            return true;
        }
        String value = aiPayload.getStructured().getChiefComplaint().getValue();
        if (!StringUtils.hasText(value)) {
            return true;
        }
        String v = value.trim();
        return "未提及".equals(v) || "原文未明确提及".equals(v) || "未明确提及".equals(v);
    }

    /**
     * 规则 3：QC_MISSING_ALLERGY_RECORD（MEDIUM）——原文未出现“过敏”字样。
     */
    private QcIssue checkMissingAllergyRecord(String raw) {
        if (raw.contains("过敏")) {
            return null;
        }
        return buildRuleIssue("QC_MISSING_ALLERGY_RECORD", "MEDIUM", "未记录药物过敏史",
                "病历原文未出现“过敏”相关记录，无法确认患者是否存在药物或食物过敏史。"
                        + "建议明确书写过敏史（如“过敏史：无明确过敏史”或具体过敏药物名称），保障临床用药安全。");
    }

    /**
     * 规则 4：QC_MISSING_VITAL_SIGNS（MEDIUM）——缺少体温/血压/心率/BP/HR/T/P 等任一生命体征标识。
     */
    private QcIssue checkMissingVitalSigns(String raw) {
        if (hasVitalSigns(raw)) {
            return null;
        }
        return buildRuleIssue("QC_MISSING_VITAL_SIGNS", "MEDIUM", "生命体征记录不完整",
                "病历原文未检出体温、血压、心率、脉搏（T/血压/BP/心率/HR/P）等基本生命体征标识记录，"
                        + "建议补充完整的生命体征测量数值。");
    }

    /** 判断原文是否包含任一基本生命体征标识（兼容中文名、英文缩写+数值、血压数值格式、SpO2）。 */
    private boolean hasVitalSigns(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String upper = raw.toUpperCase();
        if (raw.contains("体温") || raw.contains("血压") || raw.contains("心率") || raw.contains("脉搏")
                || raw.contains("血氧") || upper.contains("SPO2")) {
            return true;
        }
        return VITAL_ABBR_PATTERN.matcher(raw).find() || BP_VALUE_PATTERN.matcher(raw).find();
    }

    /**
     * 规则 5：QC_ALLERGY_CONFLICT（HIGH，扣 25 分特例）——患者过敏/不耐受药物出现在本次用药/处理计划语境中。
     *
     * <p>精准控制三步：① 从患者档案过敏史提取过敏药物集合（青霉素过敏联动阿莫西林）；
     * ② 仅扫描含用药/处理计划意图词的句子，排除“过敏史/既往服用后不良反应”等陈述句；
     * ③ 命中后截取包含冲突药物词与计划意图词的原文子串作为证据并写入精确偏移。</p>
     */
    private QcIssue checkAllergyConflict(PatientInfo patient, String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String allergyText = patient != null ? patient.getAllergyHistory() : null;
        if (!StringUtils.hasText(allergyText)) {
            allergyText = extractAllergyTextFromRaw(raw);
        }
        Set<String> allergens = extractAllergens(allergyText);
        if (allergens.isEmpty()) {
            return null;
        }

        int segStart = 0;
        int length = raw.length();
        for (int i = 0; i <= length; i++) {
            boolean isEnd = i == length;
            if (!isEnd) {
                char c = raw.charAt(i);
                if (c != '。' && c != '\n' && c != '\r' && c != '；' && c != ';') {
                    continue;
                }
            }
            int segEnd = i;
            String seg = raw.substring(segStart, segEnd);
            if (isPlanContextSegment(seg)) {
                for (String drug : DRUG_KEYWORDS) {
                    if (!allergens.contains(drug)) {
                        continue;
                    }
                    int drugIdx = raw.indexOf(drug, segStart);
                    if (drugIdx < 0 || drugIdx + drug.length() > segEnd) {
                        continue;
                    }
                    return buildAllergyConflictIssue(raw, allergyText, drug, segStart, segEnd, drugIdx);
                }
            }
            segStart = i + 1;
        }
        return null;
    }

    /**
     * 判断切分片段是否属于“本次用药/处理/诊疗计划”语境（排除纯过敏史及既往服药不良反应描述）。
     */
    private boolean isPlanContextSegment(String seg) {
        if (!StringUtils.hasText(seg)) {
            return false;
        }
        boolean hasIntent = PLAN_INTENT_KEYWORDS.stream().anyMatch(seg::contains);
        if (!hasIntent) {
            return false;
        }
        boolean hasHistoryMarker = HISTORY_MARKERS.stream().anyMatch(seg::contains);
        if (hasHistoryMarker) {
            boolean hasStrongPlan = STRONG_PLAN_MARKERS.stream().anyMatch(seg::contains);
            if (!hasStrongPlan) {
                return false;
            }
        }
        return true;
    }

    /** 从患者过敏史文本提取过敏/不耐受药物关键词集合（排除明确否认的语句，含青霉素交叉过敏联动）。 */
    private Set<String> extractAllergens(String allergyText) {
        Set<String> allergens = new LinkedHashSet<>();
        if (!StringUtils.hasText(allergyText)) {
            return allergens;
        }
        String[] clauses = allergyText.split("[、，,；;。\\n\\r]");
        for (String clause : clauses) {
            if (!StringUtils.hasText(clause) || clause.contains("否认")) {
                continue;
            }
            for (String drug : DRUG_KEYWORDS) {
                if (clause.contains(drug)) {
                    allergens.add(drug);
                }
            }
        }
        if (allergens.contains("青霉素")) {
            // 青霉素过敏与阿莫西林同属青霉素类，存在交叉过敏风险
            allergens.add("阿莫西林");
        }
        return allergens;
    }

    /** 当患者档案过敏史为空时，尝试从病历原文的过敏史句中兜底提取。 */
    private String extractAllergyTextFromRaw(String raw) {
        int idx = raw.indexOf("过敏史");
        if (idx < 0) {
            return null;
        }
        int end = idx + 30;
        String tail = raw.substring(idx, Math.min(raw.length(), end));
        String[] parts = SEGMENT_SPLIT_PATTERN.split(tail, 2);
        return parts.length > 0 ? parts[0] : tail;
    }

    /** 构造过敏冲突质控项，精确截取冲突药物在计划语境中的原文片段作为高亮区间。 */
    private QcIssue buildAllergyConflictIssue(String raw, String allergyText, String drug,
                                              int segStart, int segEnd, int drugIdx) {
        // 向药物前方回溯最近的计划动词（如“拟予”“给予”“口服”），使证据可读性更强
        int lookBackStart = Math.max(segStart, drugIdx - 12);
        String prefix = raw.substring(lookBackStart, drugIdx);
        int start = Math.max(segStart, drugIdx - 3);
        String[] verbs = {"拟予", "予以", "给予", "拟用", "口服", "静滴", "予", "用"};
        int bestLocalPos = -1;
        int bestVerbLen = 0;
        for (String verb : verbs) {
            int pos = prefix.lastIndexOf(verb);
            if (pos < 0) {
                continue;
            }
            int endLocal = pos + verb.length();
            int bestEndLocal = bestLocalPos >= 0 ? bestLocalPos + bestVerbLen : -1;
            if (bestLocalPos < 0 || endLocal > bestEndLocal || (endLocal == bestEndLocal && verb.length() > bestVerbLen)) {
                bestLocalPos = pos;
                bestVerbLen = verb.length();
            }
        }
        if (bestLocalPos >= 0 && lookBackStart + bestLocalPos < drugIdx) {
            start = lookBackStart + bestLocalPos;
        }
        int end = Math.min(segEnd, Math.max(drugIdx + drug.length() + 4, start + drug.length() + 4));

        String evidenceQuote = raw.substring(start, end);
        int finalStart = start;
        int finalEnd = end;
        TextMatchUtil.MatchResult matchResult = TextMatchUtil.match(raw, evidenceQuote);
        if (matchResult != null && TextMatchUtil.EXACT.equals(matchResult.getMatchStatus())
                && matchResult.getStartOffset() != null && matchResult.getEndOffset() != null
                && matchResult.getStartOffset() >= 0
                && matchResult.getEndOffset() <= raw.length()) {
            // 校验匹配区间确实包含冲突药物，避免 indexOf 命中了前文过敏史中的同名药物
            String matchedSlice = raw.substring(matchResult.getStartOffset(), matchResult.getEndOffset());
            if (matchedSlice.contains(drug) && matchResult.getStartOffset() >= segStart) {
                finalStart = matchResult.getStartOffset();
                finalEnd = matchResult.getEndOffset();
                evidenceQuote = matchedSlice;
            }
        }

        QcIssue issue = buildRuleIssue("QC_ALLERGY_CONFLICT", "HIGH", "疑似过敏/不耐受药物冲突预警",
                "患者存在「" + drug + "」过敏/不耐受史（过敏史：" + abbreviate(allergyText.trim(), 80) + "），"
                        + "但本次诊疗计划中拟使用含「" + drug + "」方案，存在严重用药安全风险，请立即核实调整用药！");
        issue.setEvidenceQuote(evidenceQuote);
        issue.setStartOffset(finalStart);
        issue.setEndOffset(finalEnd);
        return issue;
    }

    /**
     * 规则 6：QC_HIGH_RISK_NO_FOLLOWUP（LOW）——高危（riskLevel=HIGH）病历未交代监护/转诊/告知/随访/急诊/复查。
     */
    private QcIssue checkHighRiskNoFollowUp(String raw, AiAnalysisPayload aiPayload) {
        if (aiPayload == null || !"HIGH".equalsIgnoreCase(aiPayload.getRiskLevel())) {
            return null;
        }
        boolean hasFollowUp = FOLLOWUP_KEYWORDS.stream().anyMatch(raw::contains);
        if (hasFollowUp) {
            return null;
        }
        return buildRuleIssue("QC_HIGH_RISK_NO_FOLLOWUP", "LOW", "高危病情处置与随访交代不足",
                "患者当前综合风险等级为 HIGH（高危），但病历原文未包含监护、转诊、告知、随访、急诊或复查等处置与交代关键词，"
                        + "建议补充危重病情告知、监护措施或明确随访复查计划。");
    }

    /** 统一构造 RULE 来源、初始状态为 OPEN 的规则质控项。 */
    private QcIssue buildRuleIssue(String ruleCode, String severity, String title, String description) {
        QcIssue issue = new QcIssue();
        issue.setRuleCode(ruleCode);
        issue.setIssueSource("RULE");
        issue.setSeverity(severity);
        issue.setTitle(title);
        issue.setDescription(description);
        issue.setEvidenceQuote(null);
        issue.setStartOffset(-1);
        issue.setEndOffset(-1);
        issue.setHandleStatus("OPEN");
        return issue;
    }

    /** 字符串超长截断（null 安全）。 */
    private String abbreviate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }
}
