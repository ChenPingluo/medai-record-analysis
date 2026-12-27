/**
 * 原文区间安全切分高亮纯函数（C 与 D 共享，严禁配合 v-html 使用）。
 *
 * 用法：在 Vue 模板中通过 v-for 遍历返回片段，普通片段用 <span>{{ seg.text }}</span>，
 * 高亮片段用 <mark :data-evidence-id="seg.evidenceKey" :class="...">{{ seg.text }}</mark>。
 */

/**
 * 将原文按给定证据区间安全切分为有序文本片段数组（自动过滤非法区间、去重叠，active 聚焦区间优先保留）。
 *
 * @param {string} rawContent 病历原文
 * @param {Array<{ startOffset: number, endOffset: number, evidenceKey?: string, active?: boolean }>} ranges 证据区间列表
 * @returns {Array<{ text: string, isMark: boolean, active: boolean, evidenceKey: string|null }>} 片段列表（所有 text 拼接严格等于原文）
 */
export function splitHighlightSegments(rawContent, ranges) {
  const raw = typeof rawContent === 'string' ? rawContent : ''
  if (!raw) {
    return []
  }

  // 1. 过滤非法区间（非整数、负偏移、倒置区间、超出原文长度）
  const valid = []
  if (Array.isArray(ranges)) {
    for (const item of ranges) {
      if (!item || typeof item !== 'object') {
        continue
      }
      const start = item.startOffset
      const end = item.endOffset
      if (!Number.isInteger(start) || !Number.isInteger(end)) {
        continue
      }
      if (start < 0 || end <= start || end > raw.length) {
        continue
      }
      valid.push({
        start,
        end,
        active: item.active === true,
        evidenceKey: item.evidenceKey === undefined || item.evidenceKey === null ? null : String(item.evidenceKey)
      })
    }
  }

  // 2. active=true 的聚焦区间排最前优先保留；同优先级下按起始位置升序、较长区间优先
  const sortedCandidates = [...valid].sort((a, b) => {
    if (a.active !== b.active) {
      return a.active ? -1 : 1
    }
    if (a.start !== b.start) {
      return a.start - b.start
    }
    return (b.end - b.start) - (a.end - a.start)
  })

  // 3. 贪心挑选互不重叠区间，随后按原文位置升序排列以便顺序切片
  const selected = []
  for (const candidate of sortedCandidates) {
    const overlaps = selected.some((picked) => candidate.start < picked.end && picked.start < candidate.end)
    if (!overlaps) {
      selected.push(candidate)
    }
  }
  selected.sort((a, b) => a.start - b.start)

  // 4. 顺序切分纯文本片段，不拼接任何 HTML 字符串，彻底杜绝 XSS
  const segments = []
  let cursor = 0
  for (const range of selected) {
    if (range.start > cursor) {
      segments.push({ text: raw.slice(cursor, range.start), isMark: false, active: false, evidenceKey: null })
    }
    segments.push({
      text: raw.slice(range.start, range.end),
      isMark: true,
      active: range.active,
      evidenceKey: range.evidenceKey
    })
    cursor = range.end
  }
  if (cursor < raw.length || segments.length === 0) {
    segments.push({ text: raw.slice(cursor), isMark: false, active: false, evidenceKey: null })
  }
  return segments
}
