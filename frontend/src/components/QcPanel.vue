<template>
  <div ref="panelRootRef" class="qc-panel">
    <!-- 顶部质控得分与统计概览 -->
    <div class="qc-summary-card">
      <div class="score-badge" :class="scoreLevelClass">
        <div class="score-num">{{ score ?? 100 }}</div>
        <div class="score-unit">质控分</div>
      </div>
      <div class="summary-meta">
        <div class="summary-title-row">
          <span class="summary-title">规则引擎 + AI 质控问题清单</span>
          <el-tag size="small" type="info" effect="plain">共 {{ issues.length }} 项</el-tag>
        </div>
        <div class="summary-tags">
          <el-tag
            v-if="openHighCount > 0"
            type="danger"
            effect="dark"
            size="small"
            class="open-high-tag"
          >
            还有 {{ openHighCount }} 项严重缺陷未处置
          </el-tag>
          <el-tag v-else type="success" effect="light" size="small">严重缺陷已全部处置</el-tag>
          <span class="pending-count-text">待处理：{{ openCount }} 项</span>
        </div>
      </div>
    </div>

    <!-- 快速筛选 -->
    <div class="qc-filter-bar">
      <el-radio-group v-model="activeFilter" size="small">
        <el-radio-button value="ALL">全部 ({{ issues.length }})</el-radio-button>
        <el-radio-button value="OPEN">待处理 ({{ openCount }})</el-radio-button>
        <el-radio-button value="HIGH">严重缺陷 ({{ highCount }})</el-radio-button>
      </el-radio-group>
    </div>

    <el-empty
      v-if="filteredIssues.length === 0"
      :description="issues.length === 0 ? '暂无质控问题，病历书写规范' : '当前筛选条件下无质控问题'"
      :image-size="80"
    />

    <!-- 质控问题卡片列表 -->
    <div v-else class="qc-list">
      <div
        v-for="item in filteredIssues"
        :key="item.id"
        class="qc-item"
        :class="[
          'sev-border-' + (item.severity || 'LOW'),
          { 'is-flashing': flashingId === item.id }
        ]"
        :data-qc-id="item.id"
      >
        <!-- 顶行标签 -->
        <div class="qc-item-top">
          <div class="tag-group">
            <span class="source-badge" :class="item.issueSource === 'RULE' ? 'src-rule' : 'src-ai'">
              {{ item.issueSource === 'RULE' ? '规则引擎' : 'AI 语义' }}
            </span>
            <el-tag size="small" :type="severityTagType(item.severity)" effect="dark">
              {{ severityLabel(item.severity) }}
            </el-tag>
            <el-tag size="small" :type="handleTagType(item.handleStatus)" effect="light">
              {{ handleLabel(item.handleStatus) }}
            </el-tag>
          </div>
          <el-button
            v-if="hasValidOffset(item)"
            link
            type="primary"
            size="small"
            class="locate-btn"
            @click="emitLocate(item)"
          >
            📍 原文定位
          </el-button>
          <span v-else class="no-offset-tip">无原文定位（缺项类）</span>
        </div>

        <!-- 标题与编码 -->
        <div class="qc-title">{{ item.title }}</div>
        <div class="qc-code">{{ item.ruleCode }}</div>

        <!-- 问题描述 -->
        <div class="qc-desc">{{ item.description }}</div>

        <!-- 原文摘录 -->
        <div
          v-if="item.evidenceQuote"
          class="qc-quote"
          :class="{ 'is-clickable': hasValidOffset(item) }"
          @click="hasValidOffset(item) && emitLocate(item)"
        >
          原文摘录：{{ item.evidenceQuote }}
        </div>

        <!-- 已处置信息 -->
        <div v-if="item.handleStatus && item.handleStatus !== 'OPEN'" class="handled-info">
          <div v-if="item.handleNote" class="handled-note">处置说明：{{ item.handleNote }}</div>
          <div class="handled-meta">
            {{ handleLabel(item.handleStatus) }}
            <template v-if="item.handledAt"> · {{ formatTime(item.handledAt) }}</template>
          </div>
        </div>

        <!-- 处置操作区（只读模式下隐藏） -->
        <div v-if="!readonly" class="qc-actions">
          <el-input
            v-model="noteMap[item.id]"
            size="small"
            maxlength="300"
            clearable
            placeholder="填写处置说明（可选），如：已停用阿司匹林改用氯吡格雷"
            class="note-input"
          />
          <div class="action-btns">
            <el-button
              size="small"
              type="primary"
              :loading="handlingId === item.id"
              :disabled="handlingId !== null && handlingId !== item.id"
              @click="doHandle(item, 'CONFIRMED')"
            >
              确认
            </el-button>
            <el-button
              size="small"
              type="success"
              :loading="handlingId === item.id"
              :disabled="handlingId !== null && handlingId !== item.id"
              @click="doHandle(item, 'FIXED')"
            >
              已修订
            </el-button>
            <el-button
              size="small"
              :loading="handlingId === item.id"
              :disabled="handlingId !== null && handlingId !== item.id"
              @click="doHandle(item, 'IGNORED')"
            >
              忽略
            </el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { handleQcIssue } from '../api/review'

/**
 * QcPanel 质控问题面板（成员 D）。
 * - Props: issues 问题列表、score 质控得分、readonly 只读模式
 * - Emits: handled 处置成功后通知父组件刷新；locate 点击原文定位携带 issue
 */
const props = defineProps({
  issues: { type: Array, default: () => [] },
  score: { type: Number, default: 100 },
  readonly: { type: Boolean, default: false }
})

const emit = defineEmits(['handled', 'locate'])

const panelRootRef = ref(null)
const activeFilter = ref('ALL')
const noteMap = reactive({})
const handlingId = ref(null)
const flashingId = ref(null)

const openHighCount = computed(() =>
  (props.issues || []).filter((i) => i.severity === 'HIGH' && i.handleStatus === 'OPEN').length
)
const openCount = computed(() => (props.issues || []).filter((i) => i.handleStatus === 'OPEN').length)
const highCount = computed(() => (props.issues || []).filter((i) => i.severity === 'HIGH').length)

const filteredIssues = computed(() => {
  const list = props.issues || []
  if (activeFilter.value === 'OPEN') {
    return list.filter((i) => i.handleStatus === 'OPEN')
  }
  if (activeFilter.value === 'HIGH') {
    return list.filter((i) => i.severity === 'HIGH')
  }
  return list
})

const scoreLevelClass = computed(() => {
  const s = Number(props.score ?? 100)
  if (s >= 90) return 'score-good'
  if (s >= 75) return 'score-warn'
  return 'score-bad'
})

function hasValidOffset(item) {
  return (
    item &&
    item.startOffset !== null &&
    item.startOffset !== undefined &&
    item.endOffset !== null &&
    item.endOffset !== undefined &&
    item.startOffset >= 0 &&
    item.endOffset > item.startOffset
  )
}

function emitLocate(item) {
  emit('locate', item)
}

async function doHandle(item, handleStatus) {
  if (handlingId.value !== null || !item || !item.id) {
    return
  }
  handlingId.value = item.id
  try {
    const updated = await handleQcIssue(item.id, {
      handleStatus,
      handleNote: noteMap[item.id] || ''
    })
    noteMap[item.id] = ''
    ElMessage.success('质控项已处置')
    emit('handled', updated)
  } catch (err) {
    ElMessage.error((err && err.message) || '处置失败')
  } finally {
    handlingId.value = null
  }
}

function severityTagType(severity) {
  if (severity === 'HIGH') return 'danger'
  if (severity === 'MEDIUM') return 'warning'
  return 'info'
}

function severityLabel(severity) {
  if (severity === 'HIGH') return '严重'
  if (severity === 'MEDIUM') return '中度'
  return '提醒'
}

function handleTagType(status) {
  if (status === 'CONFIRMED' || status === 'FIXED') return 'success'
  if (status === 'IGNORED') return 'info'
  return 'warning'
}

function handleLabel(status) {
  const map = {
    OPEN: '待处理',
    CONFIRMED: '已确认',
    IGNORED: '已忽略',
    FIXED: '已修订'
  }
  return map[status] || status || '待处理'
}

function formatTime(val) {
  if (!val) return ''
  return String(val).replace('T', ' ').slice(0, 19)
}

/**
 * 暴露给父组件：归档被 409 拦截时，切换到“待处理”筛选并将第一张未处理 HIGH 卡片滚动至可视区且闪烁高亮。
 */
async function focusFirstOpenHigh() {
  activeFilter.value = 'OPEN'
  await nextTick()
  const root = panelRootRef.value
  if (!root) return
  const firstHigh = (props.issues || []).find((i) => i.severity === 'HIGH' && i.handleStatus === 'OPEN')
  let target = null
  if (firstHigh) {
    target = root.querySelector(`[data-qc-id="${firstHigh.id}"]`)
  }
  if (!target) {
    target = root.querySelector('.qc-item.is-flashing') || root.querySelector('.qc-item')
  }
  if (target) {
    target.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }
  if (firstHigh) {
    flashingId.value = firstHigh.id
    setTimeout(() => {
      if (flashingId.value === firstHigh.id) {
        flashingId.value = null
      }
    }, 2400)
  }
}

function scrollToTop() {
  if (panelRootRef.value) {
    panelRootRef.value.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

defineExpose({ focusFirstOpenHigh, scrollToTop })
</script>

<style scoped>
.qc-panel {
  width: 100%;
}

.qc-summary-card {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 16px;
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  margin-bottom: 12px;
}

.score-badge {
  width: 78px;
  height: 78px;
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: #ffffff;
}

.score-good {
  background: linear-gradient(135deg, #52c41a, #389e0d);
}

.score-warn {
  background: linear-gradient(135deg, #faad14, #d46b08);
}

.score-bad {
  background: linear-gradient(135deg, #ff4d4f, #cf1322);
}

.score-num {
  font-size: 28px;
  font-weight: 700;
  line-height: 1.1;
}

.score-unit {
  font-size: 12px;
  opacity: 0.92;
  margin-top: 4px;
}

.summary-meta {
  flex: 1;
  min-width: 0;
}

.summary-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.summary-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2d3d;
}

.summary-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.open-high-tag {
  animation: pulse-danger 2s infinite;
}

@keyframes pulse-danger {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.82;
  }
}

.pending-count-text {
  font-size: 12px;
  color: #5c6b7f;
}

.qc-filter-bar {
  margin-bottom: 12px;
}

.qc-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.qc-item {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 14px 16px;
  border-left: 4px solid #8c9bad;
  transition: box-shadow 0.2s ease, background-color 0.2s ease;
}

.qc-item:hover {
  box-shadow: 0 4px 14px rgba(15, 31, 56, 0.1);
}

.sev-border-HIGH {
  border-left-color: #cf1322;
}

.sev-border-MEDIUM {
  border-left-color: #fa8c16;
}

.sev-border-LOW {
  border-left-color: #1677ff;
}

.qc-item.is-flashing {
  background-color: #fff1f0;
  box-shadow: 0 0 0 2px #ff4d4f;
}

.qc-item-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.tag-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.source-badge {
  display: inline-block;
  font-size: 12px;
  padding: 1px 8px;
  border-radius: 4px;
  line-height: 20px;
}

.src-rule {
  color: #0958d9;
  background: #e6f4ff;
  border: 1px solid #91caff;
}

.src-ai {
  color: #531dab;
  background: #f9f0ff;
  border: 1px solid #d3adf7;
}

.no-offset-tip {
  font-size: 12px;
  color: #b0b8c4;
  white-space: nowrap;
}

.qc-title {
  font-size: 14.5px;
  font-weight: 600;
  color: #1f2d3d;
  line-height: 1.45;
}

.qc-code {
  font-family: Consolas, Monaco, monospace;
  font-size: 11.5px;
  color: #8c9bad;
  margin-top: 2px;
}

.qc-desc {
  margin-top: 8px;
  font-size: 13px;
  color: #455366;
  line-height: 1.65;
}

.qc-quote {
  margin-top: 8px;
  padding: 7px 10px;
  background: #fffbe6;
  border-left: 3px solid #ffd666;
  border-radius: 4px;
  font-size: 12.5px;
  color: #613400;
  line-height: 1.55;
  word-break: break-all;
}

.qc-quote.is-clickable {
  cursor: pointer;
}

.qc-quote.is-clickable:hover {
  background: #fff3b0;
}

.handled-info {
  margin-top: 8px;
  padding: 6px 10px;
  background: #f6ffed;
  border: 1px solid #d9f7be;
  border-radius: 4px;
  font-size: 12px;
  color: #389e0d;
}

.handled-meta {
  color: #6b7c8f;
  margin-top: 2px;
}

.qc-actions {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed #e8ecf2;
}

.note-input {
  margin-bottom: 8px;
}

.action-btns {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.action-btns .el-button + .el-button {
  margin-left: 0;
}
</style>
