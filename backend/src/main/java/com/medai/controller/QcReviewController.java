package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.result.Result;
import com.medai.dto.qc.HandleQcIssueReq;
import com.medai.dto.qc.QcIssueVO;
import com.medai.dto.review.SubmitReviewReq;
import com.medai.dto.review.SubmitReviewVO;
import com.medai.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 病历质控问题处置与医生人工复核控制器（成员 D）。
 *
 * <p>注意：报告详情接口 GET /api/reports/{reportId} 归属成员 C 的 AnalysisController，此处不重复映射。</p>
 */
@RestController
@RequestMapping("/api")
public class QcReviewController {

    private final ReviewService reviewService;

    /**
     * 构造质控复核控制器。
     *
     * @param reviewService 质控复核与报告业务服务
     */
    public QcReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    /**
     * 获取指定报告下的全部质控问题列表（按严重度高→中→低排序）。
     *
     * @param reportId 分析报告 ID
     * @return 质控问题列表
     */
    @GetMapping("/reports/{reportId}/qc-issues")
    public Result<List<QcIssueVO>> listQcIssues(@PathVariable Long reportId) {
        return Result.ok(reviewService.listQcIssues(reportId));
    }

    /**
     * 处置单条质控问题（CONFIRMED / IGNORED / FIXED）。
     *
     * @param issueId 质控问题 ID
     * @param req     处置状态与备注
     * @return 处置后的质控问题对象
     */
    @PatchMapping("/qc-issues/{issueId}")
    @OperationLog(module = "病历复核", action = "处置质控问题")
    public Result<QcIssueVO> handleQcIssue(@PathVariable Long issueId, @Valid @RequestBody HandleQcIssueReq req) {
        return Result.ok("处置成功", reviewService.handleQcIssue(issueId, req));
    }

    /**
     * 提交医生人工修正与复核意见并确认归档（存在未处理 HIGH 缺陷或报告已替代时返回 409）。
     *
     * @param reportId 分析报告 ID
     * @param req      复核意见与人工修正内容
     * @return 归档结果
     */
    @PostMapping("/reports/{reportId}/review")
    @OperationLog(module = "病历复核", action = "确认复核归档")
    public Result<SubmitReviewVO> submitReview(@PathVariable Long reportId, @Valid @RequestBody SubmitReviewReq req) {
        return Result.ok("复核归档成功", reviewService.submitReview(reportId, req));
    }
}
