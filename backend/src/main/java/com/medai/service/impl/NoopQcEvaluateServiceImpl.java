package com.medai.service.impl;

import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.service.QcEvaluateService;

/**
 * 质控评估空实现占位类（不打 @Service，由 QcFallbackConfig 以 @ConditionalOnMissingBean 条件注册）。
 *
 * <p>在成员 D 合并真实 QcEvaluateServiceImpl 前，保证成员 C 的分析流程可独立编译与运行。</p>
 */
public class NoopQcEvaluateServiceImpl implements QcEvaluateService {

    /**
     * 未加载质控服务时明确失败，禁止返回未经计算的满分。
     */
    @Override
    public QcEvaluateResult evaluateAndSave(PatientInfo patient,
                                            MedicalRecordVersion version,
                                            AnalysisReport report,
                                            AiAnalysisPayload aiPayload) {
        throw new IllegalStateException("质控服务未就绪");
    }
}
