import request from '../utils/request'

/**
 * 患者档案相关接口（成员 B）。
 * 统一使用 silentError: true 交由页面精细处理错误提示（如 409 关联病历不可删除）。
 */

/** 分页查询患者列表：params { pageNum, pageSize, keyword } */
export function pagePatients(params = {}) {
  return request.get('/patients', { params, silentError: true })
}

/** 查询单个患者档案详情 */
export function getPatient(id) {
  return request.get(`/patients/${id}`, { silentError: true })
}

/** 新建患者档案 */
export function createPatient(data) {
  return request.post('/patients', data, { silentError: true })
}

/** 修改患者档案（脱敏 phone/idCard 后端自动保留原值） */
export function updatePatient(id, data) {
  return request.put(`/patients/${id}`, data, { silentError: true })
}

/** 软删除患者档案（存在关联病历时返回 code=409） */
export function deletePatient(id) {
  return request.delete(`/patients/${id}`, { silentError: true })
}

/** 查询患者名下历史病历列表 */
export function listPatientRecords(id) {
  return request.get(`/patients/${id}/records`, { silentError: true })
}
