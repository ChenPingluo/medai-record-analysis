package com.medai.service.impl;

import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.AnalysisReport;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.QcIssue;
import com.medai.service.QcEvaluateService;

import java.util.ArrayList;

/**
 * 质控评估空实现占位类（不打 @Service，由 QcFallbackConfig 以 @ConditionalOnMissingBean 条件注册）。
 *
 * <p>在成员 D 合并真实 QcEvaluateServiceImpl 前，保证成员 C 的分析流程可独立编译与运行。</p>
 */
public class NoopQcEvaluateServiceImpl implements QcEvaluateService {

    /**
     * 返回默认满分 100 与空质控问题列表，不执行任何数据库写入。
     */
    @Override
    public QcEvaluateResult evaluateAndSave(PatientInfo patient,
                                            MedicalRecordVersion version,
                                            AnalysisReport report,
                                            AiAnalysisPayload aiPayload) {
        return new QcEvaluateResult(100, new ArrayList<QcIssue>());
    }
}
