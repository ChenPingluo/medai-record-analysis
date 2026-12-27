package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.result.Result;
import com.medai.dto.analysis.AnalysisReportDetailVO;
import com.medai.dto.analysis.ModelInputPreviewVO;
import com.medai.dto.analysis.TriggerAnalysisReq;
import com.medai.dto.analysis.TriggerAnalysisVO;
import com.medai.service.AnalysisService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 智能分析与报告详情控制器（成员 C）。
 *
 * <p>注意：仅负责参数接收、校验与路由分发，不含业务逻辑；
 * GET /api/reports 列表、复核与质控问题接口归属成员 D，不在本类定义。</p>
 */
@RestController
@RequestMapping("/api")
public class AnalysisController {

    private final AnalysisService analysisService;

    /**
     * 构造控制器。
     *
     * @param analysisService 智能分析服务
     */
    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    /**
     * 触发指定病历版本的 DeepSeek 智能分析。
     *
     * @param versionId 病历版本 ID
     * @param req       可选请求体（templateId 与 confirmed）
     * @return 新报告摘要信息
     */
    @OperationLog(module = "病历分析", action = "发起DeepSeek智能分析")
    @PostMapping("/versions/{versionId}/analyses")
    public Result<TriggerAnalysisVO> triggerAnalysis(
            @PathVariable Long versionId,
            @RequestBody(required = false) @Valid TriggerAnalysisReq req) {
        TriggerAnalysisVO vo = analysisService.triggerAnalysis(versionId, req);
        return Result.ok("分析成功", vo);
    }

    /**
     * 预览指定病历版本外发模型的脱敏输入文本与生效模型配置来源。
     *
     * @param versionId  病历版本 ID
     * @param templateId 可选 Prompt 模板 ID
     * @return 脱敏输入预览 VO
     */
    @GetMapping("/versions/{versionId}/model-input-preview")
    public Result<ModelInputPreviewVO> previewModelInput(
            @PathVariable Long versionId,
            @RequestParam(required = false) Long templateId) {
        return Result.ok(analysisService.previewModelInput(versionId, templateId));
    }

    /**
     * 查询分析报告完整详情（含原文、结构化溯源、诊断、建议与质控问题列表）。
     *
     * @param reportId 报告 ID
     * @return 报告完整详情
     */
    @GetMapping("/reports/{reportId}")
    public Result<AnalysisReportDetailVO> getReportDetail(@PathVariable Long reportId) {
        return Result.ok(analysisService.getReportDetail(reportId));
    }
}
