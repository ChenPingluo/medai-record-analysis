/**
 * 只校验展示用的原文位置。保留后端模糊匹配，缺失或越界的位置不自行补齐。
 * 旧版精确定位如与引文错位，仅接受当前版本原文内唯一的逐字匹配。
 */
export function verifyEvidenceRange(item, raw) {
  if (!item) return item
  const { startOffset: start, endOffset: end, matchStatus } = item
  const unlocated = () => ({ ...item, startOffset: null, endOffset: null })
  if (matchStatus === 'UNMATCHED') return unlocated()
  if (!Number.isInteger(start) || !Number.isInteger(end) || start < 0 || end <= start || end > raw.length) {
    return unlocated()
  }
  const quote = item.evidenceQuote?.trim()
  if (!quote || matchStatus === 'FUZZY' || raw.slice(start, end) === quote) return item
  const index = raw.indexOf(quote)
  if (index < 0 || raw.indexOf(quote, index + 1) !== -1) return unlocated()
  return { ...item, startOffset: index, endOffset: index + quote.length }
}
