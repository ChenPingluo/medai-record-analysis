<template>
  <section class="record-reader" aria-label="病历原文阅读器">
    <!-- 顶部文档元信息与可选高亮控制（始终可见，不随正文滚动丢失） -->
    <header ref="headRef" class="reader-head">
      <div class="reader-identity">
        <div class="patient-line">
          <span class="patient-name">{{ patientName }}</span>
          <span v-if="patientMeta" class="patient-meta">{{ patientMeta }}</span>
        </div>
        <div v-if="hasAllergyAlert" class="allergy-alert" role="alert">
          <el-icon class="allergy-icon"><WarningFilled /></el-icon>
          <span>过敏警示：{{ patient.allergyHistory }}</span>
        </div>
        <div v-else-if="patient.allergyHistory" class="allergy-plain">
          过敏史：{{ patient.allergyHistory }}
        </div>
      </div>

      <div class="reader-tools no-print">
        <button
          v-if="hasAnyLocatable"
          type="button"
          class="tool-toggle"
          :class="{ active: showAllHighlights }"
          :aria-pressed="showAllHighlights"
          @click="$emit('toggle-all-highlights', !showAllHighlights)"
        >
          {{ showAllHighlights ? '仅看当前高亮' : '显示全部标注' }}
        </button>

        <el-popover
          placement="bottom-end"
          :width="228"
          trigger="click"
        >
          <template #reference>
            <button
              type="button"
              class="tool-icon-btn"
              title="标注图例"
              aria-label="查看标注图例"
            >
              <el-icon><QuestionFilled /></el-icon>
            </button>
          </template>
          <div class="legend-popover">
            <div class="legend-title">原文标注说明</div>
            <div class="legend-row">
              <span class="legend-swatch is-active"></span>
              <span>当前聚焦的关联原文</span>
            </div>
            <div class="legend-row">
              <span class="legend-swatch is-all"></span>
              <span>全部可溯源证据（开启后显示）</span>
            </div>
            <div v-if="unmatchedNotice" class="legend-note">
              部分引用未在原文找到逐字匹配，已在右侧标为“未定位”，请人工核实。
            </div>
          </div>
        </el-popover>

        <slot name="actions" />
      </div>
    </header>

    <!-- 文档正文滚动区：按临床章节无损排版，字符偏移与原文严格一致 -->
    <div ref="scrollRef" class="reader-scroll">
      <div v-if="!rawContent" class="reader-empty">暂无病历原文内容</div>

      <article v-else class="clinical-doc">
        <div
          v-for="(block, bIdx) in sectionBlocks"
          :key="bIdx"
          class="doc-section"
          :class="{ 'is-unheaded': !block.heading }"
        >
          <component
            v-for="part in block.parts"
            :is="part.tag"
            :key="part.tag"
            :class="part.tag === 'h3' ? 'section-heading' : 'section-body'"
          >
            <template v-for="(seg, sIdx) in part.segments" :key="sIdx">
              <mark
                v-if="seg.isMark"
                class="doc-mark"
                :class="{ 'is-active': seg.active }"
                :data-evidence-id="seg.evidenceKey || ''"
                role="button"
                tabindex="0"
                @click="$emit('mark-click', seg.evidenceKey)"
                @keydown.enter.prevent="$emit('mark-click', seg.evidenceKey)"
                @keydown.space.prevent="$emit('mark-click', seg.evidenceKey)"
              >{{ seg.text }}</mark>
              <span v-else>{{ seg.text }}</span>
            </template>
          </component>
        </div>

        <div v-if="unmatchedNotice" class="unmatched-foot">
          <el-icon><InfoFilled /></el-icon>
          <span>部分引用未找到逐字匹配，已标注为“未定位”，请以原文为准核实。</span>
        </div>
      </article>
    </div>
  </section>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { splitHighlightSegments } from '../utils/highlight'

/**
 * 临床病历原文阅读器（Analysis 与 Review 共用）。
 * - 仅在展示层按标准临床章节（主诉/现病史/既往史/过敏史/体格检查/辅助检查/初步计划等）分段排版，
 *   所有高亮区间仍严格基于原始 rawContent 的字符偏移切分，不改写任何原始文本。
 * - 默认仅高亮当前聚焦证据；开启 showAllHighlights 后可叠加显示全部可定位证据。
 */
const props = defineProps({
  rawContent: { type: String, default: '' },
  patient: { type: Object, default: () => ({}) },
  ranges: { type: Array, default: () => [] },
  activeKey: { type: String, default: '' },
  showAllHighlights: { type: Boolean, default: false },
  unmatchedNotice: { type: Boolean, default: false }
})

const emit = defineEmits(['mark-click', 'toggle-all-highlights', 'head-resize'])

const headRef = ref(null)
const scrollRef = ref(null)
let headObserver = null

function reportHeadHeight() {
  const el = headRef.value
  if (!el) return
  const h = Math.round(el.getBoundingClientRect().height)
  if (h > 0) emit('head-resize', h)
}

onMounted(() => {
  reportHeadHeight()
  if (typeof ResizeObserver !== 'undefined' && headRef.value) {
    headObserver = new ResizeObserver(() => reportHeadHeight())
    headObserver.observe(headRef.value)
  }
})

onBeforeUnmount(() => {
  if (headObserver) {
    headObserver.disconnect()
    headObserver = null
  }
})

const SECTION_RE =
  /^([ \t]*)(主诉|现病史|既往史|个人史|婚育史|月经史|家族史|过敏史|体格检查|专科检查|辅助检查|实验室检查|影像学检查|初步诊断|鉴别诊断|诊断|诊疗计划|初步计划|处理意见|治疗经过|出院情况|出院医嘱|随访计划|病程记录)([ \t]*[：:][ \t]*)/

const patientName = computed(() => props.patient?.name || '未知患者')

const patientMeta = computed(() => {
  const parts = []
  const g = String(props.patient?.gender || '').toUpperCase()
  if (g === 'MALE' || g === 'M' || props.patient?.gender === '男') parts.push('男')
  else if (g === 'FEMALE' || g === 'F' || props.patient?.gender === '女') parts.push('女')
  if (props.patient?.age != null && props.patient?.age !== '') parts.push(`${props.patient.age} 岁`)
  return parts.join(' · ')
})

const hasAllergyAlert = computed(() => {
  const text = String(props.patient?.allergyHistory || '').trim()
  if (!text) return false
  return !text.includes('无明确') && !text.includes('否认') && text !== '无' && text !== '未提及' && text !== '未记录'
})

const hasAnyLocatable = computed(() =>
  (props.ranges || []).some(
    (r) =>
      r &&
      Number.isInteger(r.startOffset) &&
      Number.isInteger(r.endOffset) &&
      r.startOffset >= 0 &&
      r.endOffset > r.startOffset &&
      r.endOffset <= props.rawContent.length
  )
)

/** 根据开关决定参与高亮的区间：默认仅渲染当前 active 聚焦项，避免满屏黄色噪点 */
const effectiveRanges = computed(() => {
  const list = props.ranges || []
  if (props.showAllHighlights) {
    return list
  }
  return list.filter((r) => r && r.active === true)
})

/** 将原文按行无损切分为章节元数据（记录 bodyStart / bodyEnd 原文偏移） */
const rawSections = computed(() => {
  const text = props.rawContent || ''
  if (!text) return []

  const sections = []
  let pos = 0
  while (pos < text.length) {
    const nlIdx = text.indexOf('\n', pos)
    const lineEnd = nlIdx === -1 ? text.length : nlIdx
    const line = text.slice(pos, lineEnd)
    const match = line.match(SECTION_RE)

    if (match) {
      sections.push({
        heading: match[2],
        headingStart: pos + match[1].length,
        bodyStart: pos + match[0].length,
        bodyEnd: lineEnd
      })
    } else if (line.trim().length > 0) {
      // 无标准章节头的内容行：若上一节有标题则并入上一节，否则独立成段
      const last = sections[sections.length - 1]
      if (last && last.heading) {
        last.bodyEnd = lineEnd
      } else {
        sections.push({
          heading: '',
          bodyStart: pos,
          bodyEnd: lineEnd
        })
      }
    }
    pos = nlIdx === -1 ? text.length : nlIdx + 1
  }
  return sections
})

/** 在全量 rawContent 上做一次无损切片，再按章节边界投影到对应段落，杜绝偏移误差 */
const sectionBlocks = computed(() => {
  const text = props.rawContent || ''
  if (!text) return []

  const allSegs = splitHighlightSegments(text, effectiveRanges.value)
  // 给每个片段打上原文起止偏移
  const located = []
  let cursor = 0
  for (const seg of allSegs) {
    located.push({ ...seg, start: cursor, end: cursor + seg.text.length })
    cursor += seg.text.length
  }

  function project(start, end) {
    const segments = []
    for (const seg of located) {
      if (seg.end <= start || seg.start >= end) continue
      segments.push({
        text: text.slice(Math.max(seg.start, start), Math.min(seg.end, end)),
        isMark: seg.isMark,
        active: seg.active,
        evidenceKey: seg.evidenceKey
      })
    }
    return segments
  }

  return rawSections.value.map(sec => {
    // 标注可能仅引用章节名，或者跨过标题与正文边界。
    const parts = []
    if (sec.heading) {
      parts.push({ tag: 'h3', segments: project(sec.headingStart, sec.headingStart + sec.heading.length) })
    }
    parts.push({ tag: 'p', segments: project(sec.bodyStart, sec.bodyEnd) })
    return { heading: sec.heading, parts }
  })
})

/** 平滑滚动定位到指定 evidenceKey 的高亮标记 */
async function scrollToEvidence(key) {
  await nextTick()
  const root = scrollRef.value
  if (!root || key !== props.activeKey) return
  const target = root.querySelector('.doc-mark.is-active')

  if (target) {
    const box = target.getBoundingClientRect()
    const top = box.top - root.getBoundingClientRect().top
    if (top < 12 || top + box.height > root.clientHeight - 12) {
      root.scrollBy({ top: top - Math.max(12, (root.clientHeight - box.height) / 2), behavior: 'smooth' })
    }
  }
}

defineExpose({ scrollToEvidence })
</script>

<style scoped>
.record-reader {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #ffffff;
  overflow: hidden;
}

.reader-head {
  flex-shrink: 0;
  min-height: 56px;
  box-sizing: border-box;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px var(--panel-inset);
  border-bottom: 1px solid var(--border-soft, #ededed);
  background: #ffffff;
}

.reader-identity {
  min-width: 0;
  flex: 1;
}

.patient-line {
  display: flex;
  align-items: baseline;
  gap: 12px;
  flex-wrap: wrap;
}

.patient-name {
  font-size: var(--font-md, 16px);
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.patient-meta {
  font-size: var(--font-sm, 13px);
  color: var(--text-secondary, #4d656d);
}

.allergy-alert {
  margin-top: 6px;
  display: inline-flex;
  align-items: flex-start;
  gap: 6px;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  color: var(--danger-color, #b83b3b);
  line-height: 1.5;
}

.allergy-icon {
  font-size: 14px;
  margin-top: 3px;
  flex-shrink: 0;
}

.allergy-plain {
  margin-top: 4px;
  font-size: var(--font-sm, 13px);
  color: var(--text-secondary, #4d656d);
}

.reader-tools {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.tool-toggle {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-family: inherit;
  font-size: var(--font-xs, 12px);
  font-weight: 500;
  height: 28px;
  padding: 0 10px;
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
  transition: color 0.16s ease, border-color 0.16s ease, background-color 0.16s ease;
}

.tool-toggle:hover {
  color: var(--text-main, #10242d);
  background: #ededed;
}

.tool-toggle.active {
  color: var(--primary-color, #0d827a);
  background: var(--primary-light, #e9f5f3);
}

.tool-icon-btn {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-muted, #82979d);
  width: 28px;
  height: 28px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: color 0.15s ease, background-color 0.15s ease;
}

.tool-icon-btn:hover {
  color: var(--text-main, #10242d);
  background: #f2f6f6;
}

.legend-popover {
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: var(--font-xs, 12px);
  color: var(--text-secondary, #4d656d);
}

.legend-title {
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.legend-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.legend-swatch {
  width: 14px;
  height: 12px;
  border-radius: 3px;
  flex-shrink: 0;
}

.legend-swatch.is-active {
  background: #f9dfa0;
  border: none;
}

.legend-swatch.is-all {
  background: #fdf2c6;
  border: none;
}

.legend-note {
  padding-top: 6px;
  border-top: 1px solid var(--border-soft, #ededed);
  color: var(--text-muted, #82979d);
  line-height: 1.5;
}

.reader-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--reading-gap) var(--panel-inset) 32px;
}

.reader-empty {
  color: var(--text-muted, #82979d);
  text-align: center;
  padding: 64px 0;
  font-size: var(--font-base, 14px);
}

.clinical-doc {
  max-width: var(--reading-width);
  font-size: var(--reading-size);
  margin-inline: auto;
}

.doc-section {
  margin-top: var(--reading-gap);
}

.doc-section:first-child {
  margin-top: 0;
}

.section-heading {
  margin: 0 0 6px;
  font-size: inherit;
  font-weight: 600;
  color: var(--text-main);
  line-height: 1.5;
}

.section-body {
  margin: 0;
  font-size: inherit;
  line-height: 1.8;
  color: var(--reading-color);
  white-space: pre-wrap;
  word-break: break-word;
  overflow-wrap: anywhere;
}

.doc-mark {
  background: #fdf4d3;
  color: inherit;
  border-radius: 4px;
  padding: 1px 2px;
  margin: 0 -1px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.doc-mark:hover {
  background: #fae9ad;
}

.doc-mark.is-active {
  background: #f9dfa0;
  font-weight: 600;
}

.unmatched-foot {
  margin-top: 24px;
  padding-top: 12px;
  border-top: 1px solid var(--border-soft, #ededed);
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

@media (max-width: 992px) {
  .reader-head {
    padding: 14px 16px;
    flex-wrap: wrap;
  }
  .reader-scroll {
    padding: 18px 16px 24px;
  }
}
</style>
