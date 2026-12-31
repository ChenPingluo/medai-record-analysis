<template>
  <div ref="panelRootRef" class="qc-panel">
    <!-- 顶部精简进度头（与左侧阅读器页头保持同一高度与底部分隔横线对齐） -->
    <div class="qc-head-band">
      <div class="qc-progress-head">
        <div class="progress-left">
          <span class="qc-score">
            <span v-if="Number.isFinite(score)" class="score-num">{{ score }}</span>
            <span class="score-label">{{ Number.isFinite(score) ? '质控分' : '暂无质控评分' }}</span>
          </span>
          <span class="progress-divider" aria-hidden="true"></span>
          <span v-if="allIssues.length" class="progress-meta">
            已处理 <strong>{{ handledIssues.length }}</strong> / {{ allIssues.length }}
          </span>
        </div>
        <div class="progress-right">
          <span v-if="openHighCount > 0" class="high-remaining">
            <el-icon><WarningFilled /></el-icon>
            <span>剩余严重 {{ openHighCount }} 项</span>
          </span>
          <span v-else-if="allIssues.some(i => i.severity === 'HIGH')" class="high-cleared">
            <el-icon><CircleCheckFilled /></el-icon>
            <span>严重缺陷已处理</span>
          </span>
        </div>
      </div>

      <div v-if="allIssues.length" class="progress-track" aria-hidden="true">
        <div class="progress-fill" :style="{ width: `${progressPercent}%` }"></div>
      </div>
    </div>

    <!-- 轻量筛选栏（下划线样式，仅在问题较多或存在严重项时突出） -->
    <div v-if="allIssues.length > 0" class="qc-tabs" role="tablist" aria-label="质控筛选">
      <button
        type="button"
        role="tab"
        class="qc-tab"
        :class="{ active: activeFilter === 'OPEN' }"
        :aria-selected="activeFilter === 'OPEN'"
        @click="activeFilter = 'OPEN'"
      >
        待处理 <span class="tab-num">{{ openIssues.length }}</span>
      </button>
      <button
        type="button"
        role="tab"
        class="qc-tab"
        :class="{ active: activeFilter === 'HIGH' }"
        :aria-selected="activeFilter === 'HIGH'"
        @click="activeFilter = 'HIGH'"
      >
        严重 <span class="tab-num">{{ openHighCount }}</span>
      </button>
      <button
        type="button"
        role="tab"
        class="qc-tab"
        :class="{ active: activeFilter === 'ALL' }"
        :aria-selected="activeFilter === 'ALL'"
        @click="activeFilter = 'ALL'"
      >
        全部 <span class="tab-num">{{ allIssues.length }}</span>
      </button>
    </div>

    <!-- 完全无质控问题 -->
    <div v-if="allIssues.length === 0" class="qc-empty">
      <el-icon class="empty-ok-icon"><CircleCheckFilled /></el-icon>
      <div>本次质控未检出问题</div>
    </div>

    <template v-else>
      <!-- 待处理问题队列（渐进式单条聚焦展开） -->
      <div v-if="visiblePending.length > 0" class="issue-list" role="list">
        <div
          v-for="item in visiblePending"
          :key="item.id"
          class="issue-row"
          :class="{
            'is-expanded': expandedId === item.id,
            'is-flashing': flashingId === item.id
          }"
          :data-qc-id="item.id"
          role="listitem"
        >
          <!-- 简洁列表行头：永远可见标题与严重等级 -->
          <button
            type="button"
            class="issue-head"
            :aria-expanded="expandedId === item.id"
            @click="selectIssue(item)"
          >
            <el-icon class="expand-chevron" :class="{ open: expandedId === item.id }">
              <ArrowRight />
            </el-icon>
            <span class="sev-indicator" :class="'sev-' + (item.severity || 'LOW')">
              <el-icon v-if="item.severity === 'HIGH'"><WarningFilled /></el-icon>
              <span>{{ severityLabel(item.severity) }}</span>
            </span>
            <span class="issue-title" :title="item.ruleCode || ''">{{ item.title }}</span>
            <span v-if="!hasValidOffset(item)" class="head-hint">未定位</span>
          </button>

          <!-- 唯一展开详情区（包含合并后的引用与唯一一套操作按钮） -->
          <transition name="expand-fade">
            <div v-if="expandedId === item.id" class="issue-body">
              <div class="issue-meta">
                <span>{{ item.issueSource === 'RULE' ? '规则引擎' : 'AI 语义' }}</span>
                <span class="dot-sep">·</span>
                <span>{{ handleLabel(item.handleStatus) }}</span>
                <button
                  v-if="hasValidOffset(item)"
                  type="button"
                  class="locate-inline-btn"
                  @click.stop="emitLocate(item)"
                >
                  <el-icon><Location /></el-icon>
                  <span>定位原文</span>
                </button>
              </div>

              <p class="issue-desc">
                <span>{{ item.description }}</span>
                <span
                  v-if="item.evidenceQuote"
                  class="inline-quote"
                  :class="{ 'is-clickable': hasValidOffset(item) }"
                  @click.stop="hasValidOffset(item) && emitLocate(item)"
                >「{{ item.evidenceQuote }}」</span>
              </p>

              <!-- 操作区：仅在当前展开项出现；处置说明默认收起 -->
              <div v-if="!readonly" class="issue-actions">
                <transition name="expand-fade">
                  <div v-if="noteExpandedId === item.id" class="note-row">
                    <el-input
                      v-model="noteMap[item.id]"
                      size="small"
                      maxlength="300"
                      clearable
                      placeholder="输入处置说明（选填）"
                    />
                  </div>
                </transition>

                <div class="action-bar">
                  <button
                    type="button"
                    class="note-toggle-btn"
                    @click="toggleNote(item.id)"
                  >
                    {{ noteExpandedId === item.id ? '收起说明' : '+ 添加说明' }}
                  </button>

                  <div class="decision-btns">
                    <button
                      type="button"
                      class="qc-btn qc-btn-ignore"
                      :disabled="handlingId !== null || refreshing"
                      @click="doHandle(item, 'IGNORED')"
                    >
                      忽略
                    </button>
                    <button
                      type="button"
                      class="qc-btn qc-btn-confirm"
                      :disabled="handlingId !== null || refreshing"
                      @click="doHandle(item, 'CONFIRMED')"
                    >
                      确认
                    </button>
                    <button
                      type="button"
                      class="qc-btn qc-btn-fixed"
                      title="仅记录处置状态，不会修改病历原文"
                      :disabled="handlingId !== null || refreshing"
                      @click="doHandle(item, 'FIXED')"
                    >
                      标记已修订
                    </button>
                  </div>
                </div>
              </div>
            </div>
          </transition>
        </div>
      </div>

      <!-- 当前筛选下无待处理项 -->
      <div v-else-if="openIssues.length === 0" class="qc-done-state">
        <el-icon class="empty-ok-icon"><CircleCheckFilled /></el-icon>
        <span>全部质控项已处理完毕<template v-if="!readonly">，可填写复核意见并归档</template></span>
      </div>
      <div v-else-if="visiblePending.length === 0 && activeFilter === 'HIGH'" class="qc-done-state">
        <el-icon class="empty-ok-icon"><CircleCheckFilled /></el-icon>
        <span>当前无未处理的严重缺陷</span>
      </div>

      <!-- 已处理问题区（默认折叠收纳，允许随时重新展开查看） -->
      <section v-if="activeFilter !== 'HIGH' && handledIssues.length > 0" class="handled-section">
        <button
          type="button"
          class="handled-toggle"
          :aria-expanded="showHandled"
          @click="showHandled = !showHandled"
        >
          <el-icon class="expand-chevron" :class="{ open: showHandled }"><ArrowRight /></el-icon>
          <span>已处理 ({{ handledIssues.length }})</span>
        </button>

        <transition name="expand-fade">
          <div v-if="showHandled" class="handled-list">
            <div
              v-for="item in handledIssues"
              :key="item.id"
              class="issue-row is-handled"
              :class="{ 'is-expanded': expandedId === item.id }"
              :data-qc-id="item.id"
            >
              <button
                type="button"
                class="issue-head"
                :aria-expanded="expandedId === item.id"
                @click="selectIssue(item)"
              >
                <el-icon class="expand-chevron" :class="{ open: expandedId === item.id }">
                  <ArrowRight />
                </el-icon>
                <span class="sev-indicator is-muted-sev">{{ severityLabel(item.severity) }}</span>
                <span class="issue-title is-handled-title">{{ item.title }}</span>
                <span class="handled-badge">{{ handleLabel(item.handleStatus) }}</span>
              </button>

              <transition name="expand-fade">
                <div v-if="expandedId === item.id" class="issue-body">
                  <p class="issue-desc">
                    <span>{{ item.description }}</span>
                    <span
                      v-if="item.evidenceQuote"
                      class="inline-quote"
                      :class="{ 'is-clickable': hasValidOffset(item) }"
                      @click.stop="hasValidOffset(item) && emitLocate(item)"
                    >「{{ item.evidenceQuote }}」</span>
                  </p>
                  <div class="handled-note-line">
                    <span>{{ handleLabel(item.handleStatus) }}</span>
                    <span v-if="item.handledAt"> · {{ formatTime(item.handledAt) }}</span>
                    <span v-if="item.handleNote"> · 说明：{{ item.handleNote }}</span>
                  </div>
                </div>
              </transition>
            </div>
          </div>
        </transition>
      </section>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { handleQcIssue } from '../api/review'

/**
 * 渐进式单条聚焦质控复核面板：
 * - 待处理列表保留所有问题标题与严重等级可见；
 * - 默认展开第一条未处理严重缺陷（无严重缺陷则展开第一条待处理）；
 * - 同一时间仅展开一条详情与操作区，处置说明默认收起；
 * - 处置成功后自动推进到下一条待处理问题并触发左侧原文定位。
 */
const props = defineProps({
  issues: { type: Array, default: () => [] },
  score: { type: Number, default: null },
  rawLength: { type: Number, required: true },
  refreshing: { type: Boolean, default: false },
  readonly: { type: Boolean, default: false }
})

const emit = defineEmits(['handled', 'conflict', 'locate', 'handling'])

const panelRootRef = ref(null)
const activeFilter = ref('OPEN')
const expandedId = ref(null)
const noteExpandedId = ref(null)
const showHandled = ref(false)
const noteMap = reactive({})
const handlingId = ref(null)
const flashingId = ref(null)

const allIssues = computed(() => props.issues || [])
// 仅把未处理严重项提前，同组保持接口原序，不改变父组件数据。
const openIssues = computed(() => allIssues.value
  .filter(i => i.handleStatus === 'OPEN')
  .sort((a, b) => Number(b.severity === 'HIGH') - Number(a.severity === 'HIGH'))
)
const handledIssues = computed(() => allIssues.value.filter((i) => i.handleStatus !== 'OPEN'))
const openHighCount = computed(() => openIssues.value.filter((i) => i.severity === 'HIGH').length)

const progressPercent = computed(() => {
  if (!allIssues.value.length) return 0
  return Math.round((handledIssues.value.length / allIssues.value.length) * 100)
})

const visiblePending = computed(() => {
  if (activeFilter.value === 'HIGH') {
    return openIssues.value.filter((i) => i.severity === 'HIGH')
  }
  return openIssues.value
})

const selectedIssue = computed(() => {
  const pending = visiblePending.value.find(i => i.id === expandedId.value)
  if (pending) return pending
  if (showHandled.value && activeFilter.value !== 'HIGH') {
    return handledIssues.value.find(i => i.id === expandedId.value) || null
  }
  return null
})

// 选中的可见行是高亮的唯一来源，收起、无定位、筛选清空均通知阅读器。
watch(selectedIssue, issue => {
  noteExpandedId.value = null
  emitLocate(issue)
}, { immediate: true })

watch(activeFilter, filter => {
  showHandled.value = filter === 'ALL'
  expandedId.value = visiblePending.value[0]?.id ?? null
}, { flush: 'sync' })

watch(showHandled, visible => {
  if (!visible && handledIssues.value.some(i => i.id === expandedId.value)) expandedId.value = null
})

watch(() => props.issues, (_, previous) => {
  const wasOpen = previous?.some(i => i.id === expandedId.value && i.handleStatus === 'OPEN')
  const stillOpen = visiblePending.value.some(i => i.id === expandedId.value)
  if (!previous?.length || (wasOpen && !stillOpen) || (expandedId.value != null && !selectedIssue.value)) {
    // 服务器回读后再推进，绝不跨越当前筛选边界。
    expandedId.value = visiblePending.value[0]?.id ?? null
    if (expandedId.value != null && previous?.length) nextTick(() => scrollToIssue(expandedId.value))
  }
}, { immediate: true })

function hasValidOffset(item) {
  return item && Number.isInteger(item.startOffset) && Number.isInteger(item.endOffset) &&
    item.startOffset >= 0 && item.endOffset > item.startOffset && item.endOffset <= props.rawLength
}

function emitLocate(item) {
  if (item && selectedIssue.value !== item) return
  emit('locate', hasValidOffset(item) ? item : null)
}

function selectIssue(item) {
  expandedId.value = expandedId.value === item.id ? null : item.id
}

/** 从原文反向定位时显式展开相应行，包含已处理区。 */
function focusIssue(id) {
  const item = allIssues.value.find(i => i.id === id)
  if (!item) return
  if (!visiblePending.value.includes(item)) activeFilter.value = 'ALL'
  if (item.handleStatus !== 'OPEN') showHandled.value = true
  expandedId.value = id
  nextTick(() => scrollToIssue(id))
}

function toggleNote(id) {
  noteExpandedId.value = noteExpandedId.value === id ? null : id
}

async function doHandle(item, handleStatus) {
  if (handlingId.value !== null || props.refreshing || props.readonly || selectedIssue.value !== item) return
  emit('handling', true)
  handlingId.value = item.id
  try {
    await handleQcIssue(item.id, {
      handleStatus,
      handleNote: noteMap[item.id] || ''
    })
    noteMap[item.id] = ''
    noteExpandedId.value = null
    ElMessage.success({ message: '已处置', grouping: true, duration: 1500 })

    emit('handled')
  } catch (err) {
    if (err?.code === 409) emit('conflict')
    ElMessage.error((err && err.message) || '处置失败')
  } finally {
    handlingId.value = null
    emit('handling', false)
  }
}

function scrollToIssue(id) {
  const root = panelRootRef.value
  if (!root || !id) return
  const target = root.querySelector(`[data-qc-id="${id}"]`)
  if (target) {
    target.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
  }
}

function severityLabel(severity) {
  if (severity === 'HIGH') return '严重'
  if (severity === 'MEDIUM') return '中度'
  return '提醒'
}

function handleLabel(status) {
  const map = {
    OPEN: '待处理',
    CONFIRMED: '已确认',
    IGNORED: '已忽略',
    FIXED: '已标记修订'
  }
  return map[status] || status || '待处理'
}

function formatTime(val) {
  if (!val) return ''
  return String(val).replace('T', ' ').slice(0, 19)
}

/** 暴露给父组件：继续处理或归档被 409 拦截时，切到严重筛选并聚焦首条严重缺陷 */
function focusFirstOpenHigh() {
  activeFilter.value = 'HIGH'
  const firstHigh = visiblePending.value[0]
  if (firstHigh) {
    if (selectedIssue.value === firstHigh) emitLocate(firstHigh)
    focusIssue(firstHigh.id)
    flashingId.value = firstHigh.id
    setTimeout(() => {
      if (flashingId.value === firstHigh.id) flashingId.value = null
    }, 2200)
  }
}

function scrollToTop() {
  panelRootRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

defineExpose({ focusFirstOpenHigh, focusIssue, scrollToTop })
</script>

<style scoped>
.qc-panel {
  width: 100%;
}

/* 顶部进度概览（与左侧 reader-head 共享高度与底边横线） */
.qc-head-band {
  position: sticky;
  top: 0;
  z-index: 2;
  background: #ffffff;
  margin: 0 calc(-1 * var(--panel-inset));
  padding: 0 var(--panel-inset);
  height: var(--reader-head-height, 56px);
  box-sizing: border-box;
  display: flex;
  align-items: center;
  border-bottom: 1px solid var(--border-soft, #ededed);
}

.qc-progress-head {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.progress-left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.qc-score {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
}

.score-num {
  font-size: var(--font-xl, 24px);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.score-label {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

.progress-divider {
  width: 1px;
  height: 16px;
  background: var(--border-color, #dedede);
}

.progress-meta {
  font-size: var(--font-sm, 13px);
  color: var(--text-secondary, #4d656d);
}

.progress-meta strong {
  color: var(--text-main, #10242d);
  font-variant-numeric: tabular-nums;
}

.high-remaining {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  color: var(--danger-color, #b83b3b);
}

.high-cleared {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  color: var(--success-color, #1d7d61);
}

.progress-track {
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 2px;
  background: transparent;
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  background: var(--primary-color, #0d827a);
  transition: width 0.25s ease;
}

/* 下划线筛选栏 */
.qc-tabs {
  display: flex;
  align-items: center;
  gap: 20px;
  margin-top: 8px;
  border-bottom: 1px solid var(--border-soft, #ededed);
}

.qc-tab {
  appearance: none;
  position: relative;
  border: none;
  background: transparent;
  padding: 10px 0;
  font-family: inherit;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-secondary, #4d656d);
  display: inline-flex;
  align-items: center;
  gap: 5px;
  cursor: pointer;
  transition: color 0.15s ease;
}

.qc-tab:hover {
  color: var(--text-main, #10242d);
}

.qc-tab.active {
  color: var(--primary-color, #0d827a);
  font-weight: 600;
}

.qc-tab.active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 2px;
  background: var(--border-focus);
}

.tab-num {
  font-size: var(--font-xs, 12px);
  font-weight: 400;
  color: var(--text-muted, #82979d);
  font-variant-numeric: tabular-nums;
}

.qc-tab.active .tab-num {
  color: var(--primary-color, #0d827a);
}

/* 问题列表（细线分隔 + 唯一聚焦展开态） */
.issue-list,
.handled-list {
  display: flex;
  flex-direction: column;
}

.issue-row {
  border-bottom: 1px solid var(--border-soft, #ededed);
  transition: background-color 0.2s ease;
}

.issue-row.is-expanded {
  background: #f5f9f9;
  margin: 4px -16px;
  padding: 0 16px;
  border-radius: 10px;
  border-bottom-color: transparent;
}

.issue-row.is-flashing {
  background: #f5f9f9;
  box-shadow: none;
}

.issue-head {
  appearance: none;
  border: none;
  background: transparent;
  width: 100%;
  min-height: 46px;
  padding: 10px 2px;
  display: flex;
  align-items: center;
  gap: 10px;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
}

.expand-chevron {
  font-size: 13px;
  color: var(--text-muted, #82979d);
  flex-shrink: 0;
  transition: transform 0.2s ease, color 0.15s ease;
}

.expand-chevron.open {
  transform: rotate(90deg);
  color: var(--primary-color, #0d827a);
}

.sev-indicator {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: var(--font-xs, 12px);
  font-weight: 600;
  flex-shrink: 0;
  min-width: 44px;
}

.sev-HIGH { color: var(--danger-color, #b83b3b); }
.sev-MEDIUM { color: var(--warning-color, #a36718); }
.sev-LOW { color: var(--text-secondary, #4d656d); font-weight: 500; }
.is-muted-sev { color: var(--text-muted, #82979d); font-weight: 500; }

.issue-title {
  flex: 1;
  min-width: 0;
  font-size: var(--reading-size);
  font-weight: 500;
  color: var(--text-main, #10242d);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  overflow-wrap: anywhere;
}

.issue-row.is-expanded .issue-title {
  white-space: normal;
  font-weight: 600;
}

.is-handled-title {
  color: var(--text-secondary, #4d656d);
  font-weight: 400;
}

.head-hint {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
  flex-shrink: 0;
}

.handled-badge {
  font-size: var(--font-xs, 12px);
  color: var(--success-color, #1d7d61);
  flex-shrink: 0;
}

/* 展开详情体 */
.issue-body {
  padding: 0 4px 16px 24px;
}

.issue-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-muted, #82979d);
  margin-bottom: 8px;
}

.dot-sep {
  color: #cbd5d6;
}

.locate-inline-btn {
  appearance: none;
  border: none;
  background: transparent;
  margin-left: auto;
  padding: 2px 4px;
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--primary-color, #0d827a);
  font-family: inherit;
  font-size: var(--font-xs, 12px);
  font-weight: 500;
  cursor: pointer;
}

.locate-inline-btn:hover {
  opacity: 0.78;
}

.issue-desc {
  margin: 0;
  font-size: var(--reading-size);
  line-height: 1.8;
  color: var(--reading-color);
  max-width: var(--reading-width);
  overflow-wrap: anywhere;
}

.inline-quote {
  margin-left: 4px;
  padding: 0 4px;
  border-radius: 4px;
  background: #fbf4dc;
  color: #7c5819;
  font-size: 14px;
  word-break: break-all;
}

.inline-quote.is-clickable {
  cursor: pointer;
}

.inline-quote.is-clickable:hover {
  background: #f5e5b0;
}

/* 唯一操作区 */
.issue-actions {
  margin-top: 14px;
}

.note-row {
  margin-bottom: 10px;
}

.action-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.note-toggle-btn {
  appearance: none;
  border: none;
  background: transparent;
  padding: 4px 0;
  font-family: inherit;
  font-size: var(--font-xs, 12px);
  color: var(--text-secondary, #4d656d);
  cursor: pointer;
}

.note-toggle-btn:hover {
  color: var(--primary-color, #0d827a);
}

.decision-btns {
  display: flex;
  align-items: center;
  gap: 8px;
}

.qc-btn {
  appearance: none;
  height: 32px;
  padding: 0 8px;
  border-radius: 6px;
  font-family: inherit;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  cursor: pointer;
  transition: all 0.15s ease;
}

.qc-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.qc-btn-ignore {
  background: transparent;
  border: 1px solid transparent;
  color: var(--text-secondary);
}

.qc-btn-ignore:hover:not(:disabled) {
  background: #edf2f1;
  color: var(--text-secondary, #4d656d);
}

.qc-btn-confirm {
  background: transparent;
  border: none;
  color: var(--text-main, #10242d);
}

.qc-btn-confirm:hover:not(:disabled) {
  background: #edf2f1;
}

.qc-btn-fixed {
  padding-inline: 13px;
  background: #0f2c33;
  border: 1px solid transparent;
  color: #ffffff;
}

.qc-btn-fixed:hover:not(:disabled) {
  background: #17434d;
  border-color: transparent;
}

/* 已处理收纳区 */
.handled-section {
  margin-top: 20px;
  padding-top: 8px;
  border-top: 1px solid var(--border-color, #dedede);
}

.handled-toggle {
  appearance: none;
  border: none;
  background: transparent;
  padding: 8px 2px;
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  font-family: inherit;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  color: var(--text-secondary, #4d656d);
  cursor: pointer;
}

.handled-toggle:hover {
  color: var(--text-main, #10242d);
}

.handled-note-line {
  margin-top: 8px;
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

/* 空态与完成态 */
.qc-empty,
.qc-done-state {
  padding: 36px 16px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  font-size: var(--font-sm, 13px);
  color: var(--text-secondary, #4d656d);
  text-align: center;
}

.empty-ok-icon {
  font-size: 26px;
  color: var(--success-color, #1d7d61);
}

.expand-fade-enter-active,
.expand-fade-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.expand-fade-enter-from,
.expand-fade-leave-to {
  opacity: 0;
  transform: translateY(-3px);
}
</style>
