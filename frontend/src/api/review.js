import request from '../utils/request'

/**
 * 成员 D：病历质控、人工复核与历史报告相关 API 封装。
 * URL 均不带 /api 前缀（由 utils/request.js 的 baseURL 拼接）。
 */

/** 获取分析报告详情（调用成员 C 的 GET /api/reports/{reportId}，复核页共用） */
export function getReportDetail(reportId) {
  return request.get('/reports/' + reportId)
}

/** 获取指定报告下的全部质控问题列表 */
export function listQcIssues(reportId) {
  return request.get('/reports/' + reportId + '/qc-issues')
}

/** 处置单条质控问题（handleStatus: CONFIRMED / IGNORED / FIXED，silentError 由组件精细提示） */
export function handleQcIssue(issueId, data) {
  return request.patch('/qc-issues/' + issueId, data, { silentError: true })
}

/** 提交人工修正与医生复核意见并归档（silentError 以便页面拦截 409 质控缺陷并引导处置） */
export function submitReview(reportId, data) {
  return request.post('/reports/' + reportId + '/review', data, { silentError: true })
}

/** 分页查询历史分析报告台账 */
export function pageReports(params) {
  return request.get('/reports', { params })
}

/** 导出 Markdown 报告（返回 { fileName, content }） */
export function exportMarkdown(reportId) {
  return request.get('/reports/' + reportId + '/export-markdown')
}
