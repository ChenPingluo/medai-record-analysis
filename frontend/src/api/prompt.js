import request from '../utils/request'

/**
 * Prompt 提示词模板管理接口（成员 C，仅管理员可访问）。
 */

/** 查询所有 Prompt 模板（含停用） */
export function listPrompts() {
  return request.get('/prompts')
}

/** 查询当前生效的模型名称、来源与覆盖优先级 */
export function getModelConfig() {
  return request.get('/prompts/model-config')
}

/** 修改模板：data { name, systemPrompt, modelName, temperature, status } */
export function updatePrompt(id, data) {
  return request.put('/prompts/' + id, data)
}

/** 设为默认模板 */
export function setDefaultPrompt(id) {
  return request.post('/prompts/' + id + '/set-default')
}
