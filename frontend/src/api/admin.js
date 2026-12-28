import request from '../utils/request'

/** 获取管理端总控台聚合数据（仅管理员） */
export function getAdminDashboard() {
  return request.get('/admin/dashboard')
}

/** 分页查询回收站已删除患者（仅管理员） */
export function pageDeletedPatients(params) {
  return request.get('/admin/recycle-bin/patients', { params })
}

/** 恢复已删除患者（仅管理员，支持原归属已非医生时传 targetDoctorId，静默错误由页面处理 409 冲突） */
export function restoreDeletedPatient(id, params = {}) {
  return request.post(`/admin/recycle-bin/patients/${id}/restore`, null, { params, silentError: true })
}

/** 分页查询回收站已删除病历（仅管理员） */
export function pageDeletedRecords(params) {
  return request.get('/admin/recycle-bin/records', { params })
}

/** 恢复已删除病历（仅管理员，静默错误由页面处理联带恢复/归属冲突） */
export function restoreDeletedRecord(id, params = {}) {
  return request.post(`/admin/recycle-bin/records/${id}/restore`, null, { params, silentError: true })
}

/** 查询医生名下可交接数据概览（仅管理员） */
export function getUserOwnershipSummary(id) {
  return request.get(`/admin/users/${id}/ownership-summary`)
}

/** 批量交接医生名下在用患者与病历（仅管理员，静默错误由页面处理 409 冲突） */
export function transferUserData(id, data) {
  return request.post(`/admin/users/${id}/transfer-data`, data, { silentError: true })
}

/** 查询在用患者归属纠正概览（仅管理员，静默错误由弹窗统一提示） */
export function getPatientOwnershipSummary(id) {
  return request.get(`/admin/patients/${id}/ownership-summary`, { silentError: true })
}

/** 纠正非医生账号名下在用患者（及同归属在用病历）的归属医生（仅管理员，静默错误由页面处理 409 冲突） */
export function assignPatientOwner(id, data) {
  return request.post(`/admin/patients/${id}/assign-owner`, data, { silentError: true })
}
