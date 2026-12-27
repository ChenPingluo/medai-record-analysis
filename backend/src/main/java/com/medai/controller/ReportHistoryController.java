package com.medai.controller;

import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.dto.review.ExportMarkdownVO;
import com.medai.dto.review.ReportListItemVO;
import com.medai.dto.review.ReportListQueryReq;
import com.medai.service.ReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 历史分析报告台账与导出控制器（成员 D）。
 */
@RestController
@RequestMapping("/api/reports")
public class ReportHistoryController {

    private final ReviewService reviewService;

    /**
     * 构造历史报告控制器。
     *
     * @param reviewService 质控复核与报告业务服务
     */
    public ReportHistoryController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    /**
     * 分页查询历史分析报告台账（支持病历 ID、风险等级、报告状态、病历号/标题关键字筛选）。
     *
     * @param pageNum   页码（默认 1）
     * @param pageSize  每页条数（默认 10）
     * @param recordId  病历 ID（可选）
     * @param riskLevel 风险等级 HIGH/MEDIUM/LOW（可选）
     * @param status    报告状态 PENDING_REVIEW/REVIEWED/SUPERSEDED（可选）
     * @param keyword   病历编号或标题关键字（可选）
     * @return 报告台账分页结果
     */
    @GetMapping("")
    public Result<PageResult<ReportListItemVO>> pageReports(
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "10") Long pageSize,
            @RequestParam(required = false) Long recordId,
            @RequestParam(required = false) String riskLevel,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        ReportListQueryReq query = new ReportListQueryReq();
        query.setPageNum(pageNum);
        query.setPageSize(pageSize);
        query.setRecordId(recordId);
        query.setRiskLevel(riskLevel);
        query.setStatus(status);
        query.setKeyword(keyword);
        return Result.ok(reviewService.pageReports(query));
    }

    /**
     * 导出指定分析报告的 Markdown 文件内容。
     *
     * @param reportId 分析报告 ID
     * @return 文件名与 Markdown 文本内容
     */
    @GetMapping("/{reportId}/export-markdown")
    public Result<ExportMarkdownVO> exportMarkdown(@PathVariable Long reportId) {
        return Result.ok(reviewService.exportMarkdown(reportId));
    }
}
