import request from '../utils/request'

/**
 * 单病历上下文 AI 问答接口（成员 C）。
 */

/** 查询当前用户在指定病历下的历史问答列表 */
export function listChats(recordId) {
  return request.get('/records/' + recordId + '/chats', { silentError: true })
}

/** 发送提问：data { versionId?, question }，超时 90 秒 */
export function sendChat(recordId, data) {
  return request.post('/records/' + recordId + '/chats', data, {
    timeout: 90000,
    silentError: true
  })
}

/** 清空当前用户在指定病历下的问答记录 */
export function clearChats(recordId) {
  return request.delete('/records/' + recordId + '/chats', { silentError: true })
}
