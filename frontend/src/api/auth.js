import request from '../utils/request'

/**
 * 用户登录（关闭全局错误弹窗，由登录页统一展示友好错误提示）
 * @param {{ username: string, password: string }} data
 */
export function login(data) {
  return request.post('/auth/login', data, { silentError: true })
}

/** 获取当前登录用户最新资料 */
export function getMe() {
  return request.get('/auth/me')
}

/** 修改当前登录用户个人资料 */
export function updateProfile(data) {
  return request.put('/auth/profile', data)
}

/** 修改当前登录用户密码 */
export function updatePassword(data) {
  return request.put('/auth/password', data)
}
