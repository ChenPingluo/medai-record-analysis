<template>
  <div class="workbench-page" v-loading="loading">
    <!-- 第 1 行：开放式标题行（无框、无副文案） -->
    <section class="greeting-row">
      <h1 class="greeting-title">{{ greetingText }}，{{ doctorName }}</h1>
      <div class="greeting-actions">
        <button class="btn-ghost" type="button" :disabled="loading" @click="loadStats">
          <el-icon><Refresh /></el-icon>
          <span>刷新</span>
        </button>
        <button class="btn-primary" type="button" @click="router.push('/records/edit')">
          <el-icon><Plus /></el-icon>
          <span>新建病历</span>
        </button>
      </div>
    </section>

    <p v-if="loadFailed" role="alert" class="panel-empty">工作台加载失败，请刷新重试。</p>
    <template v-if="overview">
      <!-- 第 2 行：开放式流程指标带 -->
      <section class="metrics-strip" aria-label="核心流程指标">
        <button type="button" class="metric-item" @click="goRecords({ status: 'DRAFT' })">
          <span class="metric-label">待分析</span>
          <span class="metric-value">{{ overview.draftCount ?? '—' }}</span>
        </button>
        <button type="button" class="metric-item" @click="goRecords({ status: 'PENDING_REVIEW' })">
          <span class="metric-label">待复核</span>
          <span class="metric-value">{{ overview.pendingReviewCount ?? '—' }}</span>
        </button>
        <button type="button" class="metric-item" @click="goRecords({ status: 'REVIEWED' })">
          <span class="metric-label">已归档</span>
          <span class="metric-value">{{ overview.reviewedCount ?? '—' }}</span>
        </button>
        <div v-if="Number.isFinite(overview.avgQcScore)" class="metric-item is-static">
          <span class="metric-label">平均质控分</span>
          <span class="metric-value accent-jade">{{ overview.avgQcScore }}</span>
        </div>
      </section>

      <!-- 第 3 行：精简统计区（风险等级分布 + 横向科室分布，移除冗余趋势图） -->
      <section class="stats-grid" aria-label="统计分布">
        <div class="panel">
          <h2 class="panel-title">风险等级分布 <small class="scope-note">按当前报告统计，含演示报告</small></h2>
          <div v-show="riskTotal > 0" class="donut-wrap">
            <div class="donut-box">
              <div ref="riskChartRef" class="risk-chart"></div>
              <div class="donut-center">
                <div class="donut-total">{{ riskTotal }}</div>
                <div class="donut-sub">有效报告</div>
              </div>
            </div>

            <div class="donut-legend">
              <button
                v-for="item in riskRows"
                :key="item.key"
                type="button"
                class="legend-row"
                @click="goRecords({ riskLevel: item.level })"
              >
                <span class="legend-name">
                  <span class="swatch" :style="{ backgroundColor: item.color }"></span>
                  {{ item.label }}
                </span>
                <span class="legend-values">
                  <span class="legend-num">{{ item.count }}</span>
                  <span class="legend-pct">{{ item.pct }}%</span>
                </span>
              </button>
            </div>
          </div>
          <div v-if="!riskTotal" class="panel-empty">暂无风险分布数据</div>
        </div>

        <div class="panel">
          <h2 class="panel-title">各科室病历量{{ departmentStats.length > 5 ? '（前 5）' : '' }}</h2>
          <div v-if="deptRows.length" class="dept-list">
            <div v-for="(item, idx) in deptRows" :key="item.department" class="dept-row">
              <div class="dept-meta">
                <span class="dept-name">{{ item.department }}</span>
                <span class="dept-count">{{ item.recordCount }}</span>
              </div>
              <div class="dept-track">
                <div
                  class="dept-fill"
                  :style="{ width: `${item.pct}%`, backgroundColor: deptBarColor(idx) }"
                ></div>
              </div>
            </div>
          </div>
          <div v-else class="panel-empty">暂无科室统计数据</div>
        </div>
      </section>

      <!-- 第 4 行：待处理及高风险病历（纯字色层级，无圆点与椭圆胶囊） -->
      <section class="table-section" aria-label="待处理及高风险病历">
        <div class="table-head">
          <h2 class="panel-title">待处理及高风险病历</h2>
          <button type="button" class="view-all" @click="router.push('/records')">
            查看全部 →
          </button>
        </div>

        <el-table
          :data="todoRecords"
          class="clean-table"
          style="width: 100%"
          empty-text="暂无待处理及高风险病历"
        >
          <el-table-column prop="recordNo" label="病历号" min-width="158">
            <template #default="{ row }">
              <span class="mono">{{ row.recordNo }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="title" label="病历标题" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="record-title">{{ row.title }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="patientName" label="患者" min-width="100" />
          <el-table-column prop="department" label="科室" min-width="120" show-overflow-tooltip />
          <el-table-column label="风险" width="90">
            <template #default="{ row }">
              <span :class="riskClass(row.latestRiskLevel)">{{ riskLabel(row.latestRiskLevel) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="96">
            <template #default="{ row }">
              <span :class="statusClass(row.status)">{{ statusLabel(row.status) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="104" align="right" fixed="right">
            <template #default="{ row }">
              <button type="button" class="action-link" @click="goTodo(row)">
                {{ todoActionLabel(row) }} →
              </button>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts/core'
import { PieChart } from 'echarts/charts'
import { TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getWorkbenchStats } from '../api/stats'
import { useAuthStore } from '../stores/auth'

// 仅按需注册环图与提示模块，保持工作台分包精简
echarts.use([PieChart, TooltipComponent, CanvasRenderer])

const router = useRouter()
const authStore = useAuthStore()
const loading = ref(false)

const overview = ref(null)
const loadFailed = ref(false)
const riskDistribution = ref([])
const departmentStats = ref([])
const todoRecords = ref([])

const riskChartRef = ref(null)
let riskChart = null

const greetingText = computed(() => {
  const hour = new Date().getHours()
  if (hour < 12) return '早上好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const doctorName = computed(
  () => authStore.userInfo?.realName || authStore.userInfo?.username || '医生'
)

const RISK_META = [
  { key: 'high', label: '高风险', level: 'HIGH', color: '#be4c4c' },
  { key: 'medium', label: '中风险', level: 'MEDIUM', color: '#c89b4b' },
  { key: 'low', label: '低风险', level: 'LOW', color: '#1e8c70' }
]

const riskCountMap = computed(() => {
  return new Map(riskDistribution.value.map(item => [item.riskLevel, item.count]))
})

const riskTotal = computed(() => {
  const counts = RISK_META.map(meta => riskCountMap.value.get(meta.level))
  if (!counts.every(n => Number.isInteger(n) && n >= 0)) return null
  return counts.reduce((sum, n) => sum + n, 0)
})

const riskRows = computed(() => !riskTotal.value ? [] :
  RISK_META.map(meta => {
    const count = riskCountMap.value.get(meta.level)
    return { ...meta, count, pct: Math.round(count / riskTotal.value * 100) }
  })
)

const deptRows = computed(() => {
  const list = departmentStats.value.filter((d) => d && d.department && Number.isInteger(d.recordCount) && d.recordCount > 0)
  const max = list.reduce((acc, d) => Math.max(acc, Number(d.recordCount || 0)), 0)
  return list.slice(0, 5).map((d) => {
    const count = Number(d.recordCount || 0)
    const pct = max > 0 ? (count / max) * 100 : 0
    return { department: d.department, recordCount: count, pct }
  })
})

function deptBarColor(idx) {
  const palette = ['#1d6467', '#488787', '#74a3a0', '#97bbb8', '#b5cfcd']
  return palette[idx] || palette[palette.length - 1]
}

onMounted(() => {
  window.addEventListener('resize', handleResize)
  loadStats()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  if (riskChart) {
    riskChart.dispose()
    riskChart = null
  }
})

function handleResize() {
  if (riskChart) riskChart.resize()
}

async function loadStats() {
  if (loading.value) return
  loading.value = true
  loadFailed.value = false
  try {
    const data = await getWorkbenchStats()
    if (!data?.overview || !Array.isArray(data.todoRecords)) throw new Error('统计数据缺失')
    overview.value = data.overview
    riskDistribution.value = Array.isArray(data?.riskDistribution) ? data.riskDistribution : []
    departmentStats.value = Array.isArray(data?.departmentStats) ? data.departmentStats : []
    todoRecords.value = Array.isArray(data?.todoRecords) ? data.todoRecords : []
    await nextTick()
    renderRiskChart()
  } catch {
    riskChart?.dispose()
    riskChart = null
    overview.value = null
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

function renderRiskChart() {
  if (!riskTotal.value || !riskChartRef.value) {
    riskChart?.dispose()
    riskChart = null
    return
  }
  if (!riskChart) riskChart = echarts.init(riskChartRef.value)
  const seriesData = riskRows.value.filter(row => row.count > 0).map(row => ({
    name: row.label,
    value: row.count,
    itemStyle: { color: row.color }
  }))
  riskChart.setOption(
    {
      tooltip: { trigger: 'item', borderWidth: 0, formatter: '{b} {c} 份 ({d}%)' },
      series: [
        {
          name: '风险等级',
          type: 'pie',
          radius: ['66%', '86%'],
          center: ['50%', '50%'],
          avoidLabelOverlap: false,
          label: { show: false },
          labelLine: { show: false },
          itemStyle: { borderColor: '#ffffff', borderWidth: 2 },
          data: seriesData
        }
      ]
    },
    true
  )
}

function riskLabel(level) {
  switch (String(level || '').toUpperCase()) {
    case 'HIGH':
      return '高危'
    case 'MEDIUM':
      return '中危'
    case 'LOW':
      return '低危'
    default:
      return '未评估'
  }
}

function riskClass(level) {
  switch (String(level || '').toUpperCase()) {
    case 'HIGH':
      return 'risk-high'
    case 'MEDIUM':
      return 'risk-mid'
    case 'LOW':
      return 'risk-low'
    default:
      return 'risk-muted'
  }
}

function statusLabel(status) {
  switch (String(status || '').toUpperCase()) {
    case 'DRAFT':
      return '待分析'
    case 'ANALYZING':
      return '分析中'
    case 'PENDING_REVIEW':
      return '待复核'
    case 'REVIEWED':
      return '已归档'
    case 'FAILED':
      return '分析失败'
    default:
      return status || '未知'
  }
}

function statusClass(status) {
  const key = String(status || '').toUpperCase()
  if (key === 'PENDING_REVIEW') return 'status-text status-pending'
  if (key === 'FAILED') return 'status-text status-danger'
  return 'status-text'
}

function goRecords(query) {
  router.push({ path: '/records', query })
}

function todoActionLabel(row) {
  if (row.status === 'DRAFT' || row.status === 'FAILED') {
    return '去分析'
  }
  if (row.status === 'PENDING_REVIEW') {
    return '去复核'
  }
  return '查看报告'
}

function goTodo(row) {
  if (row.status === 'DRAFT' || row.status === 'FAILED') {
    router.push(`/records/${row.recordId}/analysis`)
    return
  }
  if (row.status === 'PENDING_REVIEW') {
    if (row.latestReportId) {
      router.push(`/reports/${row.latestReportId}/review`)
    } else {
      router.push(`/records/${row.recordId}/analysis`)
    }
    return
  }
  if (row.latestReportId) {
    router.push(`/records/${row.recordId}/analysis?reportId=${row.latestReportId}`)
  } else {
    router.push(`/records/${row.recordId}/analysis`)
  }
}
</script>

<style scoped>
.workbench-page {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

/* 第 1 行：开放式标题行 */
.greeting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.greeting-title {
  margin: 0;
  font-size: var(--font-xl);
  font-weight: 600;
  letter-spacing: -0.015em;
  color: var(--text-main, #10242d);
}

.greeting-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.btn-ghost {
  height: 36px;
  padding: 0 7px;
  border-radius: 6px;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-size: var(--font-sm);
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  font-family: inherit;
  transition: border-color 0.15s ease, color 0.15s ease;
}

.btn-ghost:hover {
  background: #ededed;
  color: var(--text-main, #10242d);
}

.btn-primary {
  height: 36px;
  padding: 0 16px;
  border-radius: 8px;
  border: none;
  background: linear-gradient(180deg, #163d46 0%, #0d2b32 100%);
  color: #ffffff;
  font-size: var(--font-sm);
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  font-family: inherit;
  box-shadow: 0 8px 18px -8px rgba(13, 86, 86, 0.45), inset 0 1px 0 rgba(255, 255, 255, 0.16);
  transition: transform 0.18s ease, box-shadow 0.18s ease;
}

.btn-primary:hover {
  transform: translateY(-1px);
  box-shadow: 0 12px 22px -8px rgba(13, 102, 98, 0.48), inset 0 1px 0 rgba(255, 255, 255, 0.22);
}

/* 第 2 行：开放式指标带 */
.metrics-strip {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  padding: 4px var(--content-inset);
  column-gap: calc(2 * var(--content-inset));
}

.metric-item {
  appearance: none;
  background: transparent;
  border: none;
  padding: 2px 0;
  text-align: left;
  cursor: pointer;
  font-family: inherit;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.metric-item.is-static {
  cursor: default;
}

.metric-item:not(.is-static):hover .metric-label {
  color: var(--primary-color, #0d827a);
}

.metric-label {
  font-size: var(--font-sm);
  color: var(--text-muted, #82979d);
  transition: color 0.15s ease;
}

.metric-value {
  font-size: var(--font-kpi);
  font-weight: 600;
  line-height: 1.1;
  color: var(--text-main, #10242d);
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.02em;
}

.metric-value.accent-jade {
  color: var(--primary-color, #0d827a);
}

/* 第 3 行：精简统计区 */
.stats-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px calc(2 * var(--content-inset));
  background: #fff;
  border-radius: var(--card-radius);
  padding: 20px var(--content-inset);
}

.panel {
  min-width: 0;
}

.panel-title {
  margin: 0 0 18px;
  font-size: var(--font-md);
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.scope-note { font-size: 12px; font-weight: 400; color: var(--text-secondary); }

.donut-wrap {
  display: flex;
  align-items: center;
  gap: 36px;
  min-height: 148px;
}

.donut-box {
  position: relative;
  width: 144px;
  height: 144px;
  flex-shrink: 0;
}

.risk-chart {
  width: 144px;
  height: 144px;
}

.donut-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.donut-total {
  font-size: var(--font-xl);
  font-weight: 600;
  color: var(--text-main, #10242d);
  line-height: 1.15;
  font-variant-numeric: tabular-nums;
}

.donut-sub {
  margin-top: 2px;
  font-size: var(--font-xs);
  color: var(--text-muted, #82979d);
}

.donut-legend {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.legend-row {
  appearance: none;
  border: none;
  background: transparent;
  padding: 4px 0;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: var(--font-base);
  font-family: inherit;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.legend-row:hover {
  background: #f5f9f8;
}

.legend-name {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary, #4d656d);
}

.swatch {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}

.legend-values {
  display: inline-flex;
  align-items: baseline;
}

.legend-num {
  font-weight: 600;
  color: var(--text-main, #10242d);
  font-variant-numeric: tabular-nums;
}

.legend-pct {
  margin-left: 8px;
  font-size: var(--font-xs);
  color: var(--text-muted, #82979d);
  width: 34px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

/* 横向科室分布条 */
.dept-list {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding-top: 6px;
}

.dept-row {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.dept-meta {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  font-size: var(--font-sm);
}

.dept-name {
  color: var(--text-secondary, #4d656d);
  font-weight: 500;
}

.dept-count {
  font-size: var(--font-sm);
  font-weight: 600;
  color: var(--text-main, #10242d);
  font-variant-numeric: tabular-nums;
}

.dept-track {
  height: 8px;
  width: 100%;
  border-radius: 999px;
  background: #eff4f3;
  overflow: hidden;
}

.dept-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.35s cubic-bezier(0.22, 1, 0.36, 1);
}

.panel-empty {
  min-height: 148px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--font-sm);
  color: var(--text-muted, #82979d);
}

/* 第 4 行：极简无胶囊待处理及高风险病历表 */
.table-section {
  background: #ffffff;
  border-radius: var(--card-radius);
  padding: 20px var(--content-inset) 12px;
}

.table-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.table-head .panel-title {
  margin: 0;
}

.view-all {
  border: none;
  background: transparent;
  color: var(--primary-color, #0d827a);
  font-size: var(--font-sm);
  font-weight: 500;
  cursor: pointer;
  font-family: inherit;
  padding: 4px 6px;
  border-radius: 6px;
  transition: background-color 0.15s ease;
}

.view-all:hover {
  background: #ebf5f3;
}

.clean-table :deep(th.el-table__cell) {
  background-color: transparent;
  color: var(--text-muted, #82979d);
  font-size: var(--font-xs);
  font-weight: 500;
  border-bottom: 1px solid var(--border-color, #dedede);
  padding: 10px 0;
}

.clean-table :deep(td.el-table__cell) {
  color: var(--text-main, #10242d);
  font-size: var(--font-base);
  border-bottom: 1px solid var(--border-soft, #ededed);
  padding: 14px 0;
}

.clean-table :deep(tr:last-child td.el-table__cell) {
  border-bottom: none;
}

.clean-table :deep(.el-table__row:hover > td.el-table__cell) {
  background-color: #f9fcfb;
}

.clean-table :deep(.el-table__inner-wrapper::before) {
  display: none;
}

.mono {
  font-family: var(--font-mono);
  font-size: var(--font-xs);
  color: var(--text-muted, #82979d);
  font-variant-numeric: tabular-nums;
}

.record-title {
  font-weight: 500;
  color: var(--text-main, #10242d);
}

.risk-high {
  color: var(--danger-color, #b83b3b);
  font-weight: 600;
}

.risk-mid {
  color: var(--warning-color, #a36718);
  font-weight: 500;
}

.risk-low {
  color: var(--success-color, #1d7d61);
  font-weight: 500;
}

.risk-muted {
  color: var(--text-muted, #82979d);
}

.status-text {
  color: var(--text-secondary, #4d656d);
  font-size: var(--font-sm);
}

.status-pending {
  color: var(--warning-color, #a36718);
}

.status-danger {
  color: var(--danger-color, #b83b3b);
}

.action-link {
  border: none;
  background: transparent;
  color: var(--primary-color, #0d827a);
  font-size: var(--font-sm);
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  padding: 4px 0;
  transition: opacity 0.15s ease, transform 0.15s ease;
}

.action-link:hover {
  opacity: 0.78;
  transform: translateX(2px);
}

@media (max-width: 1024px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .metrics-strip {
    grid-template-columns: repeat(2, 1fr);
    gap: 16px 0;
  }
}
</style>
