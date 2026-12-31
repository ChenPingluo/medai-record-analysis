/** 接口文档 4.1 仅允许已有报告的冲突在用户确认后重试。 */
export function isRepeatAnalysisConflict(error) {
  return error?.code === 409 && error.message === '该版本已存在分析报告，是否确认重新分析？'
}
