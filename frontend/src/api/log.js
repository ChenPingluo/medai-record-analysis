import request from '../utils/request'

/** 分页查询操作与异常日志（仅管理员） */
export function pageLogs(params) {
  return request.get('/logs', { params })
}
