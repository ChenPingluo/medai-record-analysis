package com.medai.service;

import com.medai.common.result.PageResult;
import com.medai.dto.qc.HandleQcIssueReq;
import com.medai.dto.qc.QcIssueVO;
import com.medai.dto.review.ExportMarkdownVO;
import com.medai.dto.review.ReportListItemVO;
import com.medai.dto.review.ReportListQueryReq;
import com.medai.dto.review.SubmitReviewReq;
import com.medai.dto.review.SubmitReviewVO;

import java.util.List;

/**
 * 病历质控复核与历史报告业务服务接口（成员 D）。
 */
public interface ReviewService {

    /**
     * 查询指定报告的全部质控问题（按严重度高→中→低排序），并校验当前用户数据归属。
     *
     * @param reportId 分析报告 ID
     * @return 质控问题 VO 列表
     */
    List<QcIssueVO> listQcIssues(Long reportId);

    /**
     * 处置单条质控问题（CONFIRMED / IGNORED / FIXED）。
     *
     * @param issueId 质控问题 ID
     * @param req     处置请求参数
     * @return 更新后的质控问题 VO
     */
    QcIssueVO handleQcIssue(Long issueId, HandleQcIssueReq req);

    /**
     * 医生人工修正与复核归档：拦截未处理 HIGH 缺陷与已替代报告，事务更新报告与病历状态。
     *
     * @param reportId 分析报告 ID
     * @param req      复核意见与人工修正内容
     * @return 归档结果（reportId、recordId、status、reviewedAt）
     */
    SubmitReviewVO submitReview(Long reportId, SubmitReviewReq req);

    /**
     * 分页查询历史分析报告台账（非管理员仅能查询自己主管病历的报告）。
     *
     * @param query 分页与筛选条件
     * @return 报告台账分页结果
     */
    PageResult<ReportListItemVO> pageReports(ReportListQueryReq query);

    /**
     * 导出指定分析报告的规范 Markdown 文本。
     *
     * @param reportId 分析报告 ID
     * @return 文件名与 Markdown 内容
     */
    ExportMarkdownVO exportMarkdown(Long reportId);
}
