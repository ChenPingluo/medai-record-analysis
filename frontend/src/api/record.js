import request from '../utils/request'

/**
 * 病历与版本管理相关接口（成员 B）。
 * 说明：triggerAnalysis 调用成员 C 的 /versions/{versionId}/analyses，仅在本模块封装调用，不修改 C 的 api/analysis.js。
 */

/** 上传并解析病历文件（.txt / .pdf / .docx），入参为 FormData */
export function parseRecordFile(formData) {
  return request.post('/records/parse-file', formData, { silentError: true, timeout: 60000 })
}

/** 多条件分页查询病历：params { pageNum, pageSize, keyword, department, status, riskLevel, patientId } */
export function pageRecords(params = {}) {
  return request.get('/records', { params, silentError: true })
}

/** 新建病历（事务创建主表与 v1 版本） */
export function createRecord(data) {
  return request.post('/records', data, { silentError: true })
}

/** 获取病历详情（含当前版本原文与患者摘要） */
export function getRecord(id) {
  return request.get(`/records/${id}`, { silentError: true })
}

/** 修改病历（原文变化时生成新版本） */
export function updateRecord(id, data) {
  return request.put(`/records/${id}`, data, { silentError: true })
}

/** 软删除病历 */
export function deleteRecord(id) {
  return request.delete(`/records/${id}`, { silentError: true })
}

/** 获取病历历史版本列表（按版本号倒序） */
export function listRecordVersions(id) {
  return request.get(`/records/${id}/versions`, { silentError: true })
}

/** 获取指定版本完整详情 */
export function getVersion(versionId) {
  return request.get(`/versions/${versionId}`, { silentError: true })
}

/**
 * 触发指定版本的 DeepSeek 智能分析（成员 C 接口）。
 * 若返回 code=409，表示已存在报告未确认重跑，页面弹确认后传 confirmed=true 重新调用。
 */
export function triggerAnalysis(versionId, confirmed = false, templateId = null) {
  return request.post(
    '/versions/' + versionId + '/analyses',
    { confirmed, ...(templateId ? { templateId } : {}) },
    { silentError: true, timeout: 90000 }
  )
}
