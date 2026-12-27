import request from '../utils/request'

/**
 * DeepSeek 智能分析与报告详情接口（成员 C）。
 *
 * 说明：triggerAnalysis 关闭全局错误弹窗，由智能分析页自行处理 409 二次确认与 FAILED 错误卡片。
 * 另封装跨模块只读 GET 辅助函数（B 的病历/版本查询、D 的报告列表与导出），不修改 B/D 的 api 文件。
 */

/** 触发指定版本智能分析：data { confirmed, templateId }，超时 90 秒 */
export function triggerAnalysis(versionId, data = {}) {
  return request.post('/versions/' + versionId + '/analyses', data, {
    silentError: true,
    timeout: 90000
  })
}

/** 获取分析报告完整详情（含原文、结构化抽取、诊断、建议与质控问题） */
export function getReportDetail(reportId) {
  return request.get('/reports/' + reportId)
}

/** 预览指定版本外发模型的脱敏输入与当前生效模型来源 */
export function previewModelInput(versionId, templateId) {
  const params = {}
  if (templateId) params.templateId = templateId
  return request.get('/versions/' + versionId + '/model-input-preview', {
    params,
    silentError: true
  })
}

/** 获取病历详情（成员 B 接口，返回 currentVersionId、rawContent、patient 等） */
export function getRecordDetail(recordId) {
  return request.get('/records/' + recordId, { silentError: true })
}

/** 获取病历全部历史版本列表（成员 B 接口，返回 id/versionId/versionNo/rawContent/hasReport 等） */
export function listRecordVersions(recordId) {
  return request.get('/records/' + recordId + '/versions', { silentError: true })
}

/** 获取指定版本完整原文详情（成员 B 接口） */
export function getVersionDetail(versionId) {
  return request.get('/versions/' + versionId, { silentError: true })
}

/** 分页查询报告列表（成员 D 接口，支持 params { recordId, pageNum, pageSize, status }） */
export function pageReports(params = {}) {
  return request.get('/reports', { params, silentError: true })
}

/** 导出分析报告 Markdown（成员 D 接口，返回 { fileName, content } 或纯文本） */
export function exportReportMarkdown(reportId) {
  return request.get('/reports/' + reportId + '/export-markdown', { silentError: true })
}
