package com.medai.service;

import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.QcIssue;

import java.util.List;

/**
 * 病历质控评估公共服务接口（成员 C 调用，成员 D 实现，跨模块解耦契约）。
 *
 * <p>骨架阶段由 config/QcFallbackConfig 提供条件兜底空实现；成员 D 提供真实 @Service 实现后自动替代。</p>
 */
public interface QcEvaluateService {

    /**
     * 结合确定性规则引擎与 AI 语义质控项，生成并落库质控问题列表，返回综合质控评分 (0-100)。
     *
     * @param patient   患者基础信息（用于核对过敏史/年龄性别冲突）
     * @param version   当前被分析的病历版本（含 rawContent）
     * @param report    已持久化获得 ID 的分析报告
     * @param aiPayload DeepSeek 解析后的结构化载荷（含 aiQcIssues）
     * @return 质控评估结果（包含已保存的 QcIssue 列表与计算后的总分）
     */
    QcEvaluateResult evaluateAndSave(
            PatientInfo patient,
            MedicalRecordVersion version,
            AnalysisReport report,
            AiAnalysisPayload aiPayload
    );

    /**
     * 质控评估结果记录（评分 + 已落库质控问题列表）。
     *
     * @param score  质控综合得分（0-100）
     * @param issues 质控问题列表
     */
    record QcEvaluateResult(int score, List<QcIssue> issues) {
    }
}
