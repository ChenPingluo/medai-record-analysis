import request from '../utils/request'

/** 分页查询用户列表（仅管理员） */
export function pageUsers(params) {
  return request.get('/users', { params })
}

/** 新增用户（仅管理员） */
export function createUser(data) {
  return request.post('/users', data)
}

/** 修改用户资料（仅管理员） */
export function updateUser(id, data) {
  return request.put(`/users/${id}`, data)
}

/** 启用/禁用用户（仅管理员），status 为 1 或 0 */
export function updateUserStatus(id, status) {
  return request.patch(`/users/${id}/status`, { status })
}

/** 重置用户密码为 123456（仅管理员） */
export function resetUserPassword(id) {
  return request.post(`/users/${id}/reset-password`)
}
