package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.medai.common.util.TextMatchUtil;
import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.QcIssue;
import com.medai.mapper.AnalysisReportMapper;
import com.medai.mapper.QcIssueMapper;
import com.medai.service.QcEvaluateService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 病历质控评估公共服务实现（成员 D，加 @Primary 自动替代骨架 Noop 兜底实现）。
 *
 * <p>负责将确定性规则引擎（QcRuleEngine）结果与 DeepSeek 语义质控项合并、按标题/规则语义去重、
 * 用 TextMatchUtil 定位原文偏移、计算 0~100 质控分，并将结果持久化至 qc_issue 与 analysis_report.qc_summary_score。</p>
 */
@Slf4j
@Service
@Primary
public class QcEvaluateServiceImpl implements QcEvaluateService {

    /** 扣分规则：普通过敏冲突特例扣分 */
    private static final int DEDUCT_ALLERGY_CONFLICT = 25;
    /** 扣分规则：每条 HIGH 缺陷扣分 */
    private static final int DEDUCT_HIGH = 15;
    /** 扣分规则：每条 MEDIUM 缺陷扣分 */
    private static final int DEDUCT_MEDIUM = 8;
    /** 扣分规则：每条 LOW 缺陷扣分 */
    private static final int DEDUCT_LOW = 4;

    private final QcRuleEngine qcRuleEngine;
    private final QcIssueMapper qcIssueMapper;
    private final AnalysisReportMapper analysisReportMapper;

    /**
     * 构造质控评估服务。
     *
     * @param qcRuleEngine          确定性质控规则引擎
     * @param qcIssueMapper         质控问题 Mapper
     * @param analysisReportMapper  分析报告 Mapper
     */
    public QcEvaluateServiceImpl(QcRuleEngine qcRuleEngine,
                                 QcIssueMapper qcIssueMapper,
                                 AnalysisReportMapper analysisReportMapper) {
        this.qcRuleEngine = qcRuleEngine;
        this.qcIssueMapper = qcIssueMapper;
        this.analysisReportMapper = analysisReportMapper;
    }

    /**
     * 执行规则 + AI 质控合并评估并保存结果（默认加入调用方事务，独立调用时自行开启事务）。
     *
     * @param patient   患者基础信息（用于核对过敏史冲突）
     * @param version   当前被分析的病历版本（含 rawContent）
     * @param report    已持久化获得 ID 的分析报告
     * @param aiPayload DeepSeek 解析后的结构化载荷（含 aiQcIssues）
     * @return 质控评估结果（综合得分与已落库的质控问题列表）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public QcEvaluateResult evaluateAndSave(PatientInfo patient,
                                            MedicalRecordVersion version,
                                            AnalysisReport report,
                                            AiAnalysisPayload aiPayload) {
        String rawContent = version != null && version.getRawContent() != null ? version.getRawContent() : "";

        List<QcIssue> ruleIssues = qcRuleEngine.evaluate(patient, rawContent, aiPayload);
        List<QcIssue> merged = new ArrayList<>(ruleIssues);
        merged.addAll(buildAiIssues(rawContent, aiPayload, ruleIssues));

        int score = calculateScore(merged);
        if (report != null) {
            report.setQcSummaryScore(score);
        }

        Long reportId = report != null ? report.getId() : null;
        Long recordId = report != null && report.getRecordId() != null
                ? report.getRecordId() : (version != null ? version.getRecordId() : null);
        Long versionId = version != null && version.getId() != null
                ? version.getId() : (report != null ? report.getVersionId() : null);

        LocalDateTime now = LocalDateTime.now();
        for (QcIssue issue : merged) {
            issue.setReportId(reportId);
            issue.setRecordId(recordId);
            issue.setVersionId(versionId);
            if (issue.getStartOffset() == null) {
                issue.setStartOffset(-1);
            }
            if (issue.getEndOffset() == null) {
                issue.setEndOffset(-1);
            }
            if (issue.getCreatedAt() == null) {
                issue.setCreatedAt(now);
            }
        }

        // 按严重度（高→中→低）排序后落库，前端与返回列表顺序一致
        merged.sort(Comparator.comparingInt((QcIssue q) -> severityRank(q.getSeverity())));

        // 持久化到数据库：独立容错，绝不让质控落库异常中断成员 C 的分析主流程
        if (reportId != null) {
            try {
                qcIssueMapper.delete(Wrappers.lambdaQuery(QcIssue.class).eq(QcIssue::getReportId, reportId));
                for (QcIssue issue : merged) {
                    qcIssueMapper.insert(issue);
                }
                UpdateWrapper<AnalysisReport> updateWrapper = new UpdateWrapper<>();
                updateWrapper.eq("id", reportId).set("qc_summary_score", score);
                analysisReportMapper.update(null, updateWrapper);
            } catch (Exception e) {
                log.error("质控问题落库失败 (reportId={}, score={}): {}", reportId, score, e.getMessage(), e);
            }
        }

        return new QcEvaluateResult(score, merged);
    }

    /**
     * 按 docs/07 §4.2 公式计算质控综合得分（纯计算无依赖，供单测直接调用）。
     *
     * <p>满分 100：每条 HIGH 扣 15（ruleCode=QC_ALLERGY_CONFLICT 特例扣 25）、MEDIUM 扣 8、LOW 扣 4，最低 0 分。</p>
     *
     * @param issues 质控问题列表（可为 null）
     * @return 0~100 的整数质控得分
     */
    public static int calculateScore(List<QcIssue> issues) {
        int totalDeduction = 0;
        if (issues != null) {
            for (QcIssue issue : issues) {
                if (issue == null) {
                    continue;
                }
                String severity = issue.getSeverity() == null
                        ? "" : issue.getSeverity().trim().toUpperCase(Locale.ROOT);
                if ("QC_ALLERGY_CONFLICT".equals(issue.getRuleCode())) {
                    totalDeduction += DEDUCT_ALLERGY_CONFLICT;
                } else if ("HIGH".equals(severity)) {
                    totalDeduction += DEDUCT_HIGH;
                } else if ("MEDIUM".equals(severity)) {
                    totalDeduction += DEDUCT_MEDIUM;
                } else if ("LOW".equals(severity)) {
                    totalDeduction += DEDUCT_LOW;
                }
            }
        }
        return Math.max(0, 100 - totalDeduction);
    }

    /** 将 AI 语义质控项转换并去重后追加到合并列表。 */
    private List<QcIssue> buildAiIssues(String rawContent, AiAnalysisPayload aiPayload, List<QcIssue> ruleIssues) {
        List<QcIssue> aiIssues = new ArrayList<>();
        if (aiPayload == null || aiPayload.getAiQcIssues() == null) {
            return aiIssues;
        }
        for (AiAnalysisPayload.AiQcItem item : aiPayload.getAiQcIssues()) {
            if (item == null || isDuplicateAiItem(item, ruleIssues, aiIssues)) {
                continue;
            }
            QcIssue issue = new QcIssue();
            String ruleCode = StringUtils.hasText(item.getRuleCode()) ? item.getRuleCode().trim() : "AI_QC_GENERAL";
            issue.setRuleCode(truncate(ruleCode, 50));
            issue.setIssueSource("AI");
            issue.setSeverity(normalizeSeverity(item.getSeverity()));

            String title = StringUtils.hasText(item.getTitle()) ? item.getTitle().trim() : "AI 语义质控提醒";
            issue.setTitle(truncate(title, 120));
            String description = StringUtils.hasText(item.getDescription()) ? item.getDescription().trim() : title;
            issue.setDescription(truncate(description, 500));

            issue.setEvidenceQuote(StringUtils.hasText(item.getEvidenceQuote())
                    ? truncate(item.getEvidenceQuote().trim(), 300) : null);
            fillEvidenceOffsets(issue, rawContent, item.getEvidenceQuote(), item.getStartOffset(), item.getEndOffset());

            issue.setHandleStatus("OPEN");
            aiIssues.add(issue);
        }
        return aiIssues;
    }

    /** 填充证据原文偏移：优先用 TextMatchUtil 重新定位保证准确，未命中时回退合法已有偏移。 */
    private void fillEvidenceOffsets(QcIssue issue, String rawContent, String evidenceQuote,
                                     Integer fallbackStart, Integer fallbackEnd) {
        issue.setStartOffset(-1);
        issue.setEndOffset(-1);
        if (StringUtils.hasText(evidenceQuote)) {
            TextMatchUtil.MatchResult match = TextMatchUtil.match(rawContent, evidenceQuote);
            if (match != null && !TextMatchUtil.UNMATCHED.equals(match.getMatchStatus())
                    && match.getStartOffset() != null && match.getEndOffset() != null
                    && match.getStartOffset() >= 0 && match.getEndOffset() > match.getStartOffset()) {
                issue.setStartOffset(match.getStartOffset());
                issue.setEndOffset(match.getEndOffset());
                return;
            }
        }
        if (fallbackStart != null && fallbackEnd != null
                && fallbackStart >= 0 && fallbackEnd > fallbackStart
                && fallbackEnd <= (rawContent == null ? 0 : rawContent.length())) {
            issue.setStartOffset(fallbackStart);
            issue.setEndOffset(fallbackEnd);
        }
    }

    /**
     * 判断 AI 质控项是否与已存在的规则项（或已收集的 AI 项）重复，避免同一缺陷双倍扣分。
     */
    private boolean isDuplicateAiItem(AiAnalysisPayload.AiQcItem item, List<QcIssue> ruleIssues, List<QcIssue> addedAiIssues) {
        String aiTitle = item.getTitle() == null ? "" : item.getTitle().trim();
        String aiCode = item.getRuleCode() == null ? "" : item.getRuleCode().trim().toUpperCase(Locale.ROOT);

        for (QcIssue rule : ruleIssues) {
            String ruleTitle = rule.getTitle() == null ? "" : rule.getTitle().trim();
            // 标题完全相同或存在包含关系（长度 >= 4 避免短词误杀）
            if (!aiTitle.isEmpty() && !ruleTitle.isEmpty()) {
                if (aiTitle.equals(ruleTitle)
                        || (aiTitle.length() >= 4 && ruleTitle.length() >= 4
                        && (aiTitle.contains(ruleTitle) || ruleTitle.contains(aiTitle)))) {
                    return true;
                }
            }
            // 同为过敏冲突类视为重复（规则引擎已做确定性检出）
            boolean aiAllergy = aiCode.contains("ALLERGY")
                    || (!aiTitle.isEmpty() && aiTitle.contains("过敏") && aiTitle.contains("冲突"));
            boolean ruleAllergy = "QC_ALLERGY_CONFLICT".equals(rule.getRuleCode());
            if (aiAllergy && ruleAllergy) {
                return true;
            }
        }

        // 同时对 AI 自身重复项做简单去重
        for (QcIssue added : addedAiIssues) {
            if (!aiTitle.isEmpty() && aiTitle.equals(added.getTitle())) {
                return true;
            }
        }
        return false;
    }

    /** 严重度归一化：仅保留 HIGH / MEDIUM / LOW，其余归为 MEDIUM。 */
    private String normalizeSeverity(String severity) {
        if (severity != null) {
            String s = severity.trim().toUpperCase(Locale.ROOT);
            if ("HIGH".equals(s) || "MEDIUM".equals(s) || "LOW".equals(s)) {
                return s;
            }
        }
        return "MEDIUM";
    }

    /** 严重度排序权重：HIGH=0, MEDIUM=1, LOW=2，其余=3。 */
    private int severityRank(String severity) {
        if ("HIGH".equals(severity)) {
            return 0;
        }
        if ("MEDIUM".equals(severity)) {
            return 1;
        }
        if ("LOW".equals(severity)) {
            return 2;
        }
        return 3;
    }

    /** 字符串按数据库列长度安全截断（null 原样返回）。 */
    private String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }
}
