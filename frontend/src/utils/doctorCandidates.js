/**
 * 分页拉取全部启用状态的医生候选列表并按 ID 去重（修复 F05：突破单页 100 条上限）。
 *
 * @param {Function} fetchPage 分页请求函数（签名：({ pageNum, pageSize, status }) => Promise<{ list, total, pageSize }>）
 * @param {Object} [options] 可选项
 * @param {number|string|null} [options.excludeUserId] 需排除的源用户 ID
 * @param {number} [options.pageSize=100] 单页拉取条数（后端上限 100）
 * @param {number} [options.maxPages=200] 安全最大页数上限，防止异常响应死循环
 * @returns {Promise<Array<Object>>} 去重后的启用医生数组
 */
export async function loadActiveDoctorCandidates(fetchPage, options = {}) {
  const {
    excludeUserId = null,
    pageSize = 100,
    maxPages = 200
  } = options

  const normalizedPageSize = Math.max(1, Math.min(Number(pageSize) || 100, 100))
  const byId = new Map()
  let pageNum = 1
  let total = Infinity

  while (pageNum <= maxPages) {
    const data = await fetchPage({
      pageNum,
      pageSize: normalizedPageSize,
      status: 1
    })
    const list = Array.isArray(data?.list) ? data.list : []
    const parsedTotal = Number(data?.total)
    if (Number.isFinite(parsedTotal) && parsedTotal >= 0) {
      total = parsedTotal
    }

    for (const user of list) {
      if (!user || user.id === undefined || user.id === null) {
        continue
      }
      if (user.role !== 'DOCTOR') {
        continue
      }
      if (user.status !== undefined && user.status !== null && Number(user.status) !== 1) {
        continue
      }
      if (
        excludeUserId !== null &&
        excludeUserId !== undefined &&
        Number(user.id) === Number(excludeUserId)
      ) {
        continue
      }
      const key = String(user.id)
      if (!byId.has(key)) {
        byId.set(key, user)
      }
    }

    const effectiveSize = Number(data?.pageSize) > 0 ? Number(data.pageSize) : normalizedPageSize
    if (list.length === 0) {
      break
    }
    if (Number.isFinite(total)) {
      if (pageNum * effectiveSize >= total) {
        break
      }
    } else if (list.length < effectiveSize) {
      break
    }
    pageNum += 1
  }

  return Array.from(byId.values())
}
