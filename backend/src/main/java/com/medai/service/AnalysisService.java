package com.medai.service;

import com.medai.dto.analysis.AnalysisReportDetailVO;
import com.medai.dto.analysis.ModelInputPreviewVO;
import com.medai.dto.analysis.TriggerAnalysisReq;
import com.medai.dto.analysis.TriggerAnalysisVO;

/**
 * DeepSeek 智能分析与报告查询服务接口（成员 C）。
 */
public interface AnalysisService {

    /**
     * 触发指定病历版本的智能分析（三段式：短事务 A → 非事务 AI 调用 → 短事务 B）。
     *
     * @param versionId 病历版本 ID
     * @param req       触发参数（confirmed 默认 false，允许 null）
     * @return 新生成报告摘要信息
     */
    TriggerAnalysisVO triggerAnalysis(Long versionId, TriggerAnalysisReq req);

    /**
     * 预览指定病历版本外发模型的脱敏输入内容与当前生效模型来源。
     *
     * @param versionId  病历版本 ID
     * @param templateId 可选 Prompt 模板 ID
     * @return 脱敏输入预览 VO
     */
    ModelInputPreviewVO previewModelInput(Long versionId, Long templateId);

    /**
     * 查询分析报告完整详情（含原文、患者摘要、结构化抽取、诊断、建议与质控问题）。
     *
     * @param reportId 报告 ID
     * @return 报告完整详情 VO
     */
    AnalysisReportDetailVO getReportDetail(Long reportId);
}
