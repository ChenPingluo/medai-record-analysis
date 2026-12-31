<template>
  <div class="admin-dashboard" v-loading="loading">
    <div v-if="loadFailed" class="page-card" role="alert">
      管理统计加载失败，请重新加载。
      <el-button @click="loadDashboard">重新加载</el-button>
    </div>
    <div v-show="!loadFailed && systemOverview.totalRecords != null">
    <!-- 顶部开放式指标与快捷操作区（无外框，与工作台保持同一双卡视觉节奏） -->
    <section class="overview-strip" aria-label="核心治理指标与快捷操作">
      <div class="kpi-strip">
        <button type="button" class="kpi-item" @click="go('/admin/users')">
          <span class="kpi-label">系统用户与医生</span>
          <span class="kpi-value">
            {{ systemOverview.activeDoctors }}
            <span class="kpi-value-denom">/ {{ systemOverview.totalDoctors }}</span>
          </span>
        </button>

        <button type="button" class="kpi-item" @click="go('/records')">
          <span class="kpi-label">全院病历归档率</span>
          <span class="kpi-value accent-jade">
            {{ systemOverview.totalRecords > 0 ? formatPercent(systemOverview.archiveRate) : '—' }}
          </span>
        </button>

        <button type="button" class="kpi-item" @click="go('/admin/prompts')">
          <span class="kpi-label">近 7 日生成分析报告</span>
          <span class="kpi-value">{{ aiOverview.recent7dAnalyses }}</span>
        </button>

        <button type="button" class="kpi-item" @click="go({ path: '/admin/logs', query: { status: 'FAIL' } })">
          <span class="kpi-label">系统异常与回收站</span>
          <span class="kpi-value" :class="{ 'text-danger': aiOverview.recent7dFailCount > 0 }">
            {{ aiOverview.recent7dFailCount }}
          </span>
        </button>
      </div>

      <div class="runtime-actions">
        <el-button text :loading="loading" @click="loadDashboard">
          <el-icon><Refresh /></el-icon>
          <span>刷新数据</span>
        </el-button>
        <el-button text @click="go('/admin/recycle-bin')">
          <el-icon><Delete /></el-icon>
          <span>进入回收站</span>
        </el-button>
        <el-button
          type="primary"
          class="btn-indigo"
          :loading="exporting"
          :disabled="exporting"
          @click="handleExportSummary"
        >
          <el-icon><Download /></el-icon>
          <span>导出全院质控报表 (.xlsx)</span>
        </el-button>
      </div>
    </section>

    <!-- 卡片 1：3 个 ECharts 治理分析图表 -->
    <el-row class="chart-row">
      <el-col :xs="24" :lg="8">
        <div class="chart-card">
          <div class="chart-header">
            <span class="chart-title">各科室病历量{{ hasScores ? '与质控均分' : '' }}</span>
          </div>
          <div v-show="hasDeptData" ref="deptChartRef" class="chart-box"></div>
          <div v-if="!hasDeptData" class="chart-empty">
            <el-empty description="暂无科室质控数据" :image-size="72" />
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :lg="8">
        <div class="chart-card">
          <div class="chart-header">
            <span class="chart-title">高频质控缺陷 TOP 6</span>
          </div>
          <div v-show="hasTopIssuesData" ref="issueChartRef" class="chart-box"></div>
          <div v-if="!hasTopIssuesData" class="chart-empty">
            <el-empty description="暂无质控缺陷记录" :image-size="72" />
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :lg="8">
        <div class="chart-card">
          <div class="chart-header">
            <span class="chart-title">近 7 日系统运行趋势</span>
          </div>
          <div v-show="hasTrendData" ref="trendChartRef" class="chart-box"></div>
          <div v-if="!hasTrendData" class="chart-empty">
            <el-empty description="暂无近 7 日趋势数据" :image-size="72" />
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 第 4 行：双栏运营明细表 -->
    <el-row class="detail-row">
      <el-col :xs="24" :lg="12">
        <div class="panel-card">
          <div class="panel-header">
            <div>
              <span class="panel-title">医生在管工作量</span>
            </div>
            <el-button link type="primary" class="link-indigo" @click="go('/admin/users')">
              用户与交接<el-icon class="el-icon--right"><ArrowRight /></el-icon>
            </el-button>
          </div>

          <el-table
            :data="doctorWorkload"
            style="width: 100%"
            size="small"
            empty-text="暂无医生工作量数据"
          >
            <el-table-column label="医生" min-width="102" show-overflow-tooltip>
              <template #default="{ row }">
                <div class="doctor-cell">
                  <span class="doctor-name">{{ row.realName || row.username || '-' }}</span>
                  <span v-if="row.realName && row.username" class="doctor-username">
                    {{ row.username }}
                  </span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="department" label="科室" min-width="96" show-overflow-tooltip>
              <template #default="{ row }">{{ row.department || '-' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="62" align="center">
              <template #default="{ row }">
                <span :class="row.status === 1 ? 'status-on' : 'status-off'">
                  {{ row.status === 1 ? '启用' : '停用' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="patientCount" label="患者" width="52" align="right">
              <template #default="{ row }">{{ row.patientCount ?? 0 }}</template>
            </el-table-column>
            <el-table-column prop="recordCount" label="病历" width="52" align="right">
              <template #default="{ row }">{{ row.recordCount ?? 0 }}</template>
            </el-table-column>
            <el-table-column prop="reviewedCount" label="归档" width="52" align="right">
              <template #default="{ row }">{{ row.reviewedCount ?? 0 }}</template>
            </el-table-column>
            <el-table-column label="归档率" width="68" align="right">
              <template #default="{ row }">{{ row.recordCount > 0 ? formatPercent(row.archiveRate) : '—' }}</template>
            </el-table-column>
            <el-table-column label="均分" width="60" align="right">
              <template #default="{ row }">{{ formatScore(row.avgQcScore) }}</template>
            </el-table-column>
          </el-table>
        </div>
      </el-col>

      <el-col :xs="24" :lg="12">
        <div class="panel-card">
          <div class="panel-header">
            <div>
              <span class="panel-title">最新系统异常日志速览</span>
            </div>
            <el-button
              link
              type="primary"
              class="link-indigo"
              @click="go({ path: '/admin/logs', query: { status: 'FAIL' } })"
            >
              查看全部异常<el-icon class="el-icon--right"><ArrowRight /></el-icon>
            </el-button>
          </div>

          <el-table
            :data="recentFailLogs"
            style="width: 100%"
            size="small"
            empty-text="近期无系统异常日志，运行良好"
          >
            <el-table-column label="时间" width="118" show-overflow-tooltip>
              <template #default="{ row }">
                <el-tooltip
                  :content="row.createdAt || '-'"
                  placement="top"
                  :disabled="!row.createdAt"
                >
                  <span class="mono-text">{{ formatShortTime(row.createdAt) }}</span>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column prop="username" label="操作人" width="84" show-overflow-tooltip>
              <template #default="{ row }">{{ row.username || '-' }}</template>
            </el-table-column>
            <el-table-column prop="module" label="模块" width="76" show-overflow-tooltip>
              <template #default="{ row }">{{ row.module || '-' }}</template>
            </el-table-column>
            <el-table-column prop="requestUri" label="请求 URI" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.requestUri || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="errorMsg" label="异常摘要" min-width="112" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="error-snippet">{{ row.errorMsg || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="RequestId" width="78" align="center" fixed="right">
              <template #default="{ row }">
                <el-tooltip
                  v-if="row.requestId"
                  :content="`点击复制：${row.requestId}`"
                  placement="top"
                >
                  <el-button
                    link
                    type="primary"
                    size="small"
                    class="link-indigo"
                    @click="copyRequestId(row.requestId)"
                  >
                    <el-icon><CopyDocument /></el-icon>
                    <span style="margin-left: 2px">复制</span>
                  </el-button>
                </el-tooltip>
                <span v-else class="text-muted">-</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-col>
    </el-row>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowRight,
  CopyDocument,
  DataAnalysis,
  Delete,
  Download,
  FolderChecked,
  Refresh,
  UserFilled,
  WarningFilled
} from '@element-plus/icons-vue'
import * as echarts from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getAdminDashboard } from '../api/admin'
import { downloadExcel } from '../utils/download'

// 按需注册 ECharts 模块，保持 Vite 分包体积极小
echarts.use([
  BarChart,
  LineChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer
])

const router = useRouter()
const loading = ref(false)
const exporting = ref(false)

const loadFailed = ref(false)
const systemOverview = ref({})
const aiOverview = ref({})
const departmentQcStats = ref([])
const topQcIssues = ref([])
const dailySystemTrend = ref([])
const doctorWorkload = ref([])
const recentFailLogs = ref([])

// ECharts DOM 引用与非响应式实例
const deptChartRef = ref(null)
const issueChartRef = ref(null)
const trendChartRef = ref(null)
let deptChart = null
let issueChart = null
let trendChart = null

const recycleTotal = computed(
  () => Number(systemOverview.value.deletedPatients || 0) + Number(systemOverview.value.deletedRecords || 0)
)

const todayChatCount = computed(() => {
  const list = dailySystemTrend.value
  if (!list.length) {
    return '—'
  }
  return list[list.length - 1]?.chatCount ?? '—'
})

const hasScores = computed(() => departmentQcStats.value.some(row => Number.isFinite(row.avgQcScore)))
const hasDeptData = computed(() => departmentQcStats.value.length > 0)
const hasTopIssuesData = computed(() => topQcIssues.value.length > 0)
const hasTrendData = computed(() => dailySystemTrend.value.some(
  row => row.analysisCount > 0 || row.chatCount > 0 || row.failLogCount > 0
))

onMounted(() => {
  window.addEventListener('resize', handleResize)
  loadDashboard()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  disposeChart(deptChart)
  disposeChart(issueChart)
  disposeChart(trendChart)
  deptChart = null
  issueChart = null
  trendChart = null
})

function disposeChart(instance) {
  if (instance) {
    instance.dispose()
  }
}

function handleResize() {
  if (deptChart) deptChart.resize()
  if (issueChart) issueChart.resize()
  if (trendChart) trendChart.resize()
}

function go(target) {
  router.push(target)
}

function formatPercent(val) {
  return Number.isFinite(val) ? val.toFixed(1) + '%' : '—'
}

function formatScore(val) {
  if (val === null || val === undefined || val === '') {
    return '-'
  }
  const num = Number(val)
  return Number.isFinite(num) ? num.toFixed(1) : '-'
}

function formatDuration(val) {
  if (val === null || val === undefined || val === '') {
    return '-'
  }
  const num = Number(val)
  return Number.isFinite(num) ? `${Math.round(num)} ms` : '-'
}

function formatShortTime(val) {
  if (!val) {
    return '-'
  }
  const text = String(val)
  return text.length >= 19 ? text.slice(5, 19) : text
}

function escapeHtml(raw) {
  return String(raw ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

function truncateLabel(text, maxLen = 10) {
  const str = String(text || '')
  return str.length > maxLen ? `${str.slice(0, maxLen)}…` : str
}

/** 加载管理总控台聚合数据 */
async function loadDashboard() {
  loading.value = true
  try {
    const data = await getAdminDashboard()
    if (!data?.systemOverview || !data?.aiOverview) throw new Error('统计数据缺失')
    systemOverview.value = data.systemOverview
    aiOverview.value = data.aiOverview
    loadFailed.value = false
    departmentQcStats.value = Array.isArray(data?.departmentQcStats) ? data.departmentQcStats : []
    topQcIssues.value = Array.isArray(data?.topQcIssues) ? data.topQcIssues.slice(0, 6) : []
    dailySystemTrend.value = Array.isArray(data?.dailySystemTrend) ? data.dailySystemTrend : []
    doctorWorkload.value = Array.isArray(data?.doctorWorkload) ? data.doctorWorkload : []
    recentFailLogs.value = Array.isArray(data?.recentFailLogs) ? data.recentFailLogs.slice(0, 8) : []
  } catch (e) {
    loadFailed.value = true
  } finally {
    loading.value = false
    await nextTick()
    if (!loadFailed.value) renderAllCharts()
  }
}

/** 导出全院质控汇总 Excel 报表 */
async function handleExportSummary() {
  if (exporting.value) {
    return
  }
  exporting.value = true
  try {
    await downloadExcel('/admin/reports/qc-summary/export', {}, 'qc-admin-summary.xlsx')
  } catch (e) {
    // downloadExcel 内部已处理 401/403/JSON 错误体/HTML 错误页/空流提示
  } finally {
    exporting.value = false
  }
}

/** 延迟初始化或更新 ECharts 实例（容器可见后渲染，避免 0x0 尺寸异常） */
function ensureChartInstance(el, current) {
  if (!el) {
    return null
  }
  const instance = current || echarts.getInstanceByDom(el) || echarts.init(el)
  return instance
}

function renderAllCharts() {
  renderDeptChart()
  renderIssueChart()
  renderTrendChart()
}

function renderDeptChart() {
  if (!hasDeptData.value || !deptChartRef.value) {
    return
  }
  deptChart = ensureChartInstance(deptChartRef.value, deptChart)
  if (!deptChart) {
    return
  }
  const list = departmentQcStats.value
  const depts = list.map((item) => item.department || '未填科室')
  const recordCounts = list.map((item) => Number(item.recordCount || 0))
  // 无有效质控均分时保持 null 断线，避免误画成 0 分
  const avgScores = list.map((item) =>
    item.avgQcScore === null || item.avgQcScore === undefined || item.avgQcScore === ''
      ? null
      : Number(item.avgQcScore)
  )

  deptChart.setOption(
    {
      tooltip: {
        borderWidth: 0,
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        formatter: (params) => {
          const idx = params?.[0]?.dataIndex ?? 0
          const row = list[idx] || {}
          const deptLabel = escapeHtml(row.department || '未填科室')
          const scoreLabel = row.avgQcScore == null ? '-' : Number(row.avgQcScore).toFixed(1)
          return [
            `<div style="font-weight:600;margin-bottom:4px">${deptLabel}</div>`,
            `<div>病历数：<b>${Number(row.recordCount || 0)}</b> 份</div>`,
            `<div>已归档 / 待复核：${Number(row.reviewedCount || 0)} / ${Number(row.pendingReviewCount || 0)}</div>`,
            `<div>归档率：${formatPercent(row.archiveRate)} · 高风险：${Number(row.highRiskCount || 0)}</div>`,
            `<div>平均质控分：<b>${scoreLabel}</b></div>`
          ].join('')
        }
      },
      legend: {
        top: 0,
        itemWidth: 12,
        itemHeight: 10,
        textStyle: { fontSize: 12, color: '#5c6b7f' }
      },
      grid: { left: 38, right: 40, top: 38, bottom: depts.length > 4 ? 52 : 34 },
      xAxis: {
        type: 'category',
        data: depts,
        axisLabel: {
          interval: 0,
          rotate: depts.length > 4 ? 22 : 0,
          fontSize: 11,
          color: '#5c6b7f',
          formatter: (val) => truncateLabel(val, 6)
        },
        axisLine: { lineStyle: { color: '#dedede' } }
      },
      yAxis: [
        {
          type: 'value',
          name: '病历数',
          minInterval: 1,
          nameTextStyle: { color: '#8c9bad', fontSize: 11 },
          splitLine: { lineStyle: { type: 'dashed', color: '#ededed' } }
        },
        {
          type: 'value',
          show: hasScores.value,
          name: '均分',
          min: 0,
          max: 100,
          nameTextStyle: { color: '#8c9bad', fontSize: 11 },
          axisLabel: { fontSize: 11, color: '#5c6b7f' },
          splitLine: { show: false }
        }
      ],
      series: [
        {
          name: '病历数',
          type: 'bar',
          yAxisIndex: 0,
          barMaxWidth: 26,
          itemStyle: { color: '#1d6467', borderRadius: [4, 4, 0, 0] },
          data: recordCounts
        },
        ...(hasScores.value ? [{
          name: '平均质控分',
          type: 'line',
          yAxisIndex: 1,
          connectNulls: false,
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2.2, color: '#c4a466' },
          itemStyle: { color: '#c4a466' },
          data: avgScores
        }] : [])
      ]
    },
    true
  )
  deptChart.resize()
}

function renderIssueChart() {
  if (!hasTopIssuesData.value || !issueChartRef.value) {
    return
  }
  issueChart = ensureChartInstance(issueChartRef.value, issueChart)
  if (!issueChart) {
    return
  }
  // 反转顺序使最高频项显示在最上方
  const list = [...topQcIssues.value].reverse()
  const labels = list.map((item) => truncateLabel(item.title || item.ruleCode || '未命名缺陷', 10))
  const totalCounts = list.map((item) => Number(item.totalCount || 0))
  const openCounts = list.map((item) => Number(item.openCount || 0))
  const maxVal = Math.max(1, ...totalCounts)

  issueChart.setOption(
    {
      tooltip: {
        borderWidth: 0,
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        formatter: (params) => {
          const idx = params?.[0]?.dataIndex ?? 0
          const row = list[idx] || {}
          const sourceText = row.issueSource === 'RULE' ? '规则引擎 (RULE)' : row.issueSource === 'AI' ? 'AI 识别 (AI)' : escapeHtml(row.issueSource || '-')
          return [
            `<div style="font-weight:600;margin-bottom:4px">${escapeHtml(row.title || '-')}</div>`,
            `<div>规则编码：<span style="font-family:var(--font-mono)">${escapeHtml(row.ruleCode || '-')}</span></div>`,
            `<div>来源：${sourceText} · 严重度：<b>${escapeHtml(row.severity || '-')}</b></div>`,
            `<div>总命中：<b>${Number(row.totalCount || 0)}</b> 次</div>`,
            `<div>未处置 (OPEN)：<b style="color:#b83b3b">${Number(row.openCount || 0)}</b> 次</div>`
          ].join('')
        }
      },
      legend: {
        top: 0,
        itemWidth: 12,
        itemHeight: 10,
        textStyle: { fontSize: 12, color: '#5c6b7f' }
      },
      grid: { left: 138, right: 54, top: 34, bottom: 26 },
      xAxis: {
        type: 'value',
        minInterval: 1,
        max: Math.ceil(maxVal * 1.18),
        splitLine: { lineStyle: { type: 'dashed', color: '#ededed' } },
        axisLabel: { fontSize: 11, color: '#5c7278' }
      },
      yAxis: {
        type: 'category',
        data: labels,
        axisLine: { lineStyle: { color: '#dedede' } },
        axisTick: { show: false },
        axisLabel: { fontSize: 11.5, color: '#395057' }
      },
      series: [
        {
          name: '总命中',
          type: 'bar',
          barMaxWidth: 16,
          itemStyle: { color: '#d5e6e4', borderRadius: [0, 4, 4, 0] },
          label: {
            show: true,
            position: 'right',
            fontSize: 11,
            color: '#4d656d',
            formatter: (p) => {
              const row = list[p.dataIndex] || {}
              return `${Number(row.totalCount || 0)} (${Number(row.openCount || 0)})`
            }
          },
          data: totalCounts
        },
        {
          name: 'OPEN 未处置',
          type: 'bar',
          barMaxWidth: 16,
          barGap: '-100%',
          itemStyle: { color: '#be4c4c', borderRadius: [0, 4, 4, 0] },
          z: 3,
          data: openCounts
        }
      ]
    },
    true
  )
  issueChart.resize()
}

function renderTrendChart() {
  if (!hasTrendData.value || !trendChartRef.value) {
    return
  }
  trendChart = ensureChartInstance(trendChartRef.value, trendChart)
  if (!trendChart) {
    return
  }
  const list = dailySystemTrend.value
  const dates = list.map((item) => String(item.date || '').slice(5))

  trendChart.setOption(
    {
      tooltip: {
        borderWidth: 0,
        trigger: 'axis',
        formatter: (params) => {
          const idx = params?.[0]?.dataIndex ?? 0
          const fullDate = escapeHtml(list[idx]?.date || '')
          const lines = (params || []).map(
            (p) =>
              `<div><span style="display:inline-block;width:8px;height:8px;border-radius:50%;background:${p.color};margin-right:6px"></span>${escapeHtml(p.seriesName)}：<b>${Number(p.value || 0)}</b></div>`
          )
          return `<div style="font-weight:600;margin-bottom:4px">${fullDate}</div>${lines.join('')}`
        }
      },
      legend: {
        top: 0,
        itemWidth: 12,
        itemHeight: 10,
        textStyle: { fontSize: 12, color: '#5c6b7f' }
      },
      grid: { left: 34, right: 18, top: 38, bottom: 28 },
      xAxis: {
        type: 'category',
        boundaryGap: false,
        data: dates,
        axisLabel: { fontSize: 11, color: '#5c6b7f' },
        axisLine: { lineStyle: { color: '#dedede' } }
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { type: 'dashed', color: '#ededed' } },
        axisLabel: { fontSize: 11, color: '#5c6b7f' }
      },
      series: [
        {
          name: '生成报告',
          type: 'line',
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2.2, color: '#0d827a' },
          itemStyle: { color: '#0d827a' },
          areaStyle: { color: '#0d827a', opacity: 0.1 },
          data: list.map((item) => Number(item.analysisCount || 0))
        },
        {
          name: 'AI 问答',
          type: 'line',
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2, color: '#c4a466' },
          itemStyle: { color: '#c4a466' },
          data: list.map((item) => Number(item.chatCount || 0))
        },
        {
          name: '失败日志',
          type: 'line',
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2, color: '#be4c4c' },
          itemStyle: { color: '#be4c4c' },
          data: list.map((item) => Number(item.failLogCount || 0))
        }
      ]
    },
    true
  )
  trendChart.resize()
}

/** 复制 RequestId（兼容非 HTTPS 环境降级方案） */
async function copyRequestId(text) {
  if (!text) {
    return
  }
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = text
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      document.execCommand('copy')
      document.body.removeChild(textarea)
    }
    ElMessage.success('RequestId 已复制')
  } catch (e) {
    ElMessage.warning('复制失败，请手动查看日志详情复制')
  }
}
</script>

<style scoped>
.admin-dashboard {
  width: 100%;
}

.dashboard-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.header-left {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 10px;
}

.dashboard-title {
  margin: 0;
  font-size: var(--font-lg);
  font-weight: 700;
  color: #161b2e;
}

.dashboard-subtitle {
  font-size: var(--font-sm);
  color: var(--text-muted);
}

.stat-period-badge {
  font-size: var(--font-xs);
  color: var(--text-secondary, #4d656d);
}

/* 顶部开放式指标与快捷操作区（无白底框） */
.overview-strip {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px 32px;
  padding: 6px var(--content-inset) 4px;
  margin-bottom: 20px;
}

.kpi-strip {
  flex: 1 1 620px;
  display: grid;
  grid-template-columns: repeat(4, minmax(120px, 1fr));
  gap: 12px 24px;
}

.kpi-item {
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

.kpi-item:hover .kpi-label {
  color: var(--primary-color, #0d827a);
}

.kpi-label {
  font-size: var(--font-sm);
  color: var(--text-muted, #82979d);
  font-weight: 500;
  transition: color 0.15s ease;
  white-space: nowrap;
}

.kpi-value {
  font-size: var(--font-kpi);
  font-weight: 600;
  line-height: 1.1;
  color: var(--text-main, #10242d);
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.02em;
  white-space: nowrap;
}

.kpi-value.accent-jade {
  color: var(--primary-color, #0d827a);
}

.kpi-value-denom {
  font-size: var(--font-md);
  font-weight: 500;
  color: var(--text-muted, #82979d);
  margin-left: 2px;
}

.text-danger {
  color: #b83b3b;
}

.text-muted {
  color: #94a3b8;
}

.runtime-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  flex-shrink: 0;
}

/* 全页收敛为 2 张主卡片（图表卡 + 运营明细卡），与工作台一致 */
.chart-row,
.detail-row {
  background: #fff;
  border-radius: var(--card-radius);
  margin-bottom: 20px;
}

.detail-row {
  margin-bottom: 0;
}

.btn-indigo {
  --el-button-bg-color: #0f2c33;
  --el-button-border-color: transparent;
  --el-button-hover-bg-color: #17434d;
  --el-button-hover-border-color: transparent;
  --el-button-active-bg-color: #0b2228;
  --el-button-active-border-color: transparent;
}

/* 图表卡片 */
.chart-card {
  padding: 18px var(--content-inset) 12px;
  height: 344px;
  display: flex;
  flex-direction: column;
}

.chart-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.chart-title {
  font-size: var(--font-md);
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.chart-tip {
  font-size: var(--font-xs);
  color: var(--text-muted, #82979d);
}

.chart-box {
  width: 100%;
  flex: 1;
  min-height: 270px;
}

.chart-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* 双栏明细表 */
.panel-card {
  padding: 18px var(--content-inset) 14px;
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.panel-title {
  font-size: var(--font-md);
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.panel-tip {
  font-size: var(--font-xs);
  color: var(--text-muted, #82979d);
  margin-left: 4px;
}

.link-indigo {
  color: #0d827a;
}

.status-on {
  color: #1d7d61;
  font-size: var(--font-xs);
  font-weight: 500;
}

.status-off {
  color: #82979d;
  font-size: var(--font-xs);
}

.doctor-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.doctor-name {
  font-weight: 500;
  color: var(--text-main, #10242d);
}

.doctor-username {
  font-size: var(--font-xs);
  color: var(--text-muted, #82979d);
  font-family: var(--font-mono);
}

.mono-text {
  font-family: var(--font-mono);
  font-size: var(--font-xs);
  color: #496068;
}

.error-snippet {
  color: #b83b3b;
  font-size: var(--font-xs);
}

.dashboard-footnote {
  font-size: var(--font-xs);
  color: #8c9bad;
  text-align: right;
  padding: 2px 4px 8px;
}

@media (max-width: 768px) {
  .kpi-strip {
    grid-template-columns: repeat(2, minmax(120px, 1fr));
  }
  .kpi-value {
    font-size: var(--font-xl);
  }
}
</style>
