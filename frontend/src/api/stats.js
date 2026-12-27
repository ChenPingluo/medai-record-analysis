import request from '../utils/request'

/**
 * 成员 D：工作台统计看板 API。
 */

/** 获取当前登录人可见范围内的工作台统计数据 */
export function getWorkbenchStats() {
  return request.get('/stats/workbench')
}
