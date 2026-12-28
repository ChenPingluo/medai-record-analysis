<template>
  <div class="admin-dashboard" v-loading="loading">
    <!-- 顶部简洁标题条 -->
    <div class="dashboard-header">
      <div class="header-left">
        <h2 class="dashboard-title">管理总控台</h2>
        <span class="dashboard-subtitle">全院人员、病历质控、AI 运行与审计治理总览</span>
      </div>
      <div class="header-right">
        <span class="stat-period-badge">统计口径：北京时间近 7 日</span>
      </div>
    </div>

    <!-- 第 1 行：4 张核心管理 KPI 卡片（支持点击下钻） -->
    <el-row :gutter="16" class="kpi-row">
      <el-col :xs="24" :sm="12" :lg="6">
        <div
          class="kpi-card"
          role="button"
          tabindex="0"
          @click="go('/admin/users')"
          @keydown.enter="go('/admin/users')"
        >
          <div class="kpi-icon icon-indigo">
            <el-icon :size="24"><UserFilled /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">系统用户与医生</div>
            <div class="kpi-value text-indigo">
              {{ systemOverview.activeDoctors }}
              <span class="kpi-value-denom">/ {{ systemOverview.totalDoctors }}</span>
            </div>
            <div class="kpi-sub">
              管理员 {{ systemOverview.adminCount }} 人 · 已禁用 {{ systemOverview.disabledUsers }} 人
            </div>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="6">
        <div
          class="kpi-card"
          role="button"
          tabindex="0"
          @click="go('/records')"
          @keydown.enter="go('/records')"
        >
          <div class="kpi-icon icon-teal">
            <el-icon :size="24"><FolderChecked /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">全院病历归档率</div>
            <div class="kpi-value text-teal">{{ formatPercent(systemOverview.archiveRate) }}%</div>
            <div class="kpi-sub">
              {{ systemOverview.reviewedRecords }} / {{ systemOverview.totalRecords }} 份 · 均分 {{ formatScore(systemOverview.avgQcScore) }}
            </div>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="6">
        <div
          class="kpi-card"
          role="button"
          tabindex="0"
          @click="go('/admin/prompts')"
          @keydown.enter="go('/admin/prompts')"
        >
          <div class="kpi-icon icon-blue">
            <el-icon :size="24"><DataAnalysis /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">近 7 日生成分析报告</div>
            <div class="kpi-value text-blue">
              {{ aiOverview.recent7dAnalyses }}
              <span class="kpi-value-meta">累计 {{ aiOverview.totalAnalyses }}</span>
            </div>
            <div class="kpi-sub">
              REAL {{ aiOverview.realAnalysisCount }} / MOCK {{ aiOverview.mockAnalysisCount }} · {{ formatDuration(aiOverview.avgDurationMs) }}
            </div>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="6">
        <div
          class="kpi-card"
          role="button"
          tabindex="0"
          @click="go({ path: '/admin/logs', query: { status: 'FAIL' } })"
          @keydown.enter="go({ path: '/admin/logs', query: { status: 'FAIL' } })"
        >
          <div class="kpi-icon icon-danger">
            <el-icon :size="24"><WarningFilled /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">系统异常与回收站</div>
            <div class="kpi-value text-danger">
              {{ aiOverview.recent7dFailCount }}
              <span class="kpi-value-rate">{{ formatPercent(aiOverview.recent7dFailRate) }}%</span>
            </div>
            <div class="kpi-sub">
              近 7 日失败占比 · 回收站待处理 {{ recycleTotal }} 条
            </div>
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 第 2 行：运行状态与快捷操作条 -->
    <div class="runtime-bar">
      <div class="runtime-status-group">
        <div class="runtime-item">
          <span class="runtime-label">AI 运行模式</span>
          <el-tag
            :type="aiOverview.mockEnabled ? 'warning' : 'success'"
            size="small"
            effect="light"
          >
            {{ aiOverview.mockEnabled ? 'Mock 演示' : 'DeepSeek 实时' }}
          </el-tag>
        </div>
        <div class="runtime-divider"></div>
        <div class="runtime-item">
          <span class="runtime-label">生效模型</span>
          <span class="runtime-value mono-text">{{ aiOverview.effectiveModelName || '-' }}</span>
        </div>
        <div class="runtime-divider"></div>
        <div class="runtime-item">
          <span class="runtime-label">配置来源</span>
          <span class="runtime-value">{{ aiOverview.modelSourceLabel || '-' }}</span>
        </div>
        <div class="runtime-divider"></div>
        <div class="runtime-item">
          <span class="runtime-label">今日 AI 问答</span>
          <span class="runtime-value highlight-indigo">{{ todayChatCount }} 条</span>
        </div>
      </div>

      <div class="runtime-actions">
        <el-button :loading="loading" @click="loadDashboard">
          <el-icon><Refresh /></el-icon>
          <span>刷新数据</span>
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
        <el-badge :value="recycleTotal" :hidden="recycleTotal <= 0" :max="99" class="action-badge">
          <el-button @click="go('/admin/recycle-bin')">
            <el-icon><Delete /></el-icon>
            <span>进入回收站</span>
          </el-button>
        </el-badge>
      </div>
    </div>

    <!-- 第 3 行：3 个 ECharts 治理分析图表 -->
    <el-row :gutter="16" class="chart-row">
      <el-col :xs="24" :lg="8">
        <div class="chart-card">
          <div class="chart-header">
            <span class="chart-title">各科室病历量与质控均分</span>
            <span class="chart-tip">双轴组合图</span>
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
            <span class="chart-tip">命中 / OPEN 未处置</span>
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
            <span class="chart-tip">报告 / 问答 / 异常</span>
          </div>
          <div v-show="hasTrendData" ref="trendChartRef" class="chart-box"></div>
          <div v-if="!hasTrendData" class="chart-empty">
            <el-empty description="暂无近 7 日趋势数据" :image-size="72" />
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 第 4 行：双栏运营明细表 -->
    <el-row :gutter="16" class="detail-row">
      <el-col :xs="24" :lg="12">
        <div class="panel-card">
          <div class="panel-header">
            <div>
              <span class="panel-title">医生在管工作量</span>
              <span class="panel-tip">（按当前归属统计，含停用医生）</span>
            </div>
            <el-button link type="primary" class="link-indigo" @click="go('/admin/users')">
              用户与交接<el-icon class="el-icon--right"><ArrowRight /></el-icon>
            </el-button>
          </div>

          <el-table
            :data="doctorWorkload"
            style="width: 100%"
            stripe
            size="small"
            empty-text="暂无医生工作量数据"
          >
            <el-table-column label="医生" min-width="115" show-overflow-tooltip>
              <template #default="{ row }">
                <div class="doctor-cell">
                  <span class="doctor-name">{{ row.realName || row.username || '-' }}</span>
                  <span v-if="row.realName && row.username" class="doctor-username">
                    {{ row.username }}
                  </span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="department" label="科室" min-width="100" show-overflow-tooltip>
              <template #default="{ row }">{{ row.department || '-' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="70" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small" effect="light">
                  {{ row.status === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="patientCount" label="患者" width="58" align="right">
              <template #default="{ row }">{{ row.patientCount ?? 0 }}</template>
            </el-table-column>
            <el-table-column prop="recordCount" label="病历" width="58" align="right">
              <template #default="{ row }">{{ row.recordCount ?? 0 }}</template>
            </el-table-column>
            <el-table-column prop="reviewedCount" label="已归档" width="66" align="right">
              <template #default="{ row }">{{ row.reviewedCount ?? 0 }}</template>
            </el-table-column>
            <el-table-column label="归档率" width="72" align="right">
              <template #default="{ row }">{{ formatPercent(row.archiveRate) }}%</template>
            </el-table-column>
            <el-table-column label="均分" width="64" align="right">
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
              <span class="panel-tip">（前 8 条 FAIL 记录）</span>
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
            stripe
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
            <el-table-column prop="module" label="模块" width="86" show-overflow-tooltip>
              <template #default="{ row }">{{ row.module || '-' }}</template>
            </el-table-column>
            <el-table-column prop="requestUri" label="请求 URI" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.requestUri || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="errorMsg" label="异常摘要" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="error-snippet">{{ row.errorMsg || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="RequestId" width="86" align="center" fixed="right">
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

    <div class="dashboard-footnote">
      平均质控分仅统计未删除病历的当前版本有效报告；导出报表与本页统计口径保持一致。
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

const defaultSystemOverview = () => ({
  totalUsers: 0,
  totalDoctors: 0,
  activeDoctors: 0,
  disabledUsers: 0,
  adminCount: 0,
  totalPatients: 0,
  totalRecords: 0,
  reviewedRecords: 0,
  pendingReviewRecords: 0,
  archiveRate: 0,
  avgQcScore: null,
  deletedPatients: 0,
  deletedRecords: 0
})

const defaultAiOverview = () => ({
  mockEnabled: false,
  effectiveModelName: '',
  modelSourceLabel: '',
  totalAnalyses: 0,
  recent7dAnalyses: 0,
  realAnalysisCount: 0,
  mockAnalysisCount: 0,
  avgDurationMs: null,
  totalChatMessages: 0,
  recent7dChatMessages: 0,
  recent7dLogCount: 0,
  recent7dFailCount: 0,
  recent7dFailRate: 0
})

const systemOverview = ref(defaultSystemOverview())
const aiOverview = ref(defaultAiOverview())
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
    return 0
  }
  return Number(list[list.length - 1]?.chatCount || 0)
})

const hasDeptData = computed(() => departmentQcStats.value.length > 0)
const hasTopIssuesData = computed(() => topQcIssues.value.length > 0)
const hasTrendData = computed(() => dailySystemTrend.value.length > 0)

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
  const num = Number(val)
  if (!Number.isFinite(num)) {
    return '0.0'
  }
  return num.toFixed(1)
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
    systemOverview.value = { ...defaultSystemOverview(), ...(data?.systemOverview || {}) }
    aiOverview.value = { ...defaultAiOverview(), ...(data?.aiOverview || {}) }
    departmentQcStats.value = Array.isArray(data?.departmentQcStats) ? data.departmentQcStats : []
    topQcIssues.value = Array.isArray(data?.topQcIssues) ? data.topQcIssues.slice(0, 6) : []
    dailySystemTrend.value = Array.isArray(data?.dailySystemTrend) ? data.dailySystemTrend : []
    doctorWorkload.value = Array.isArray(data?.doctorWorkload) ? data.doctorWorkload : []
    recentFailLogs.value = Array.isArray(data?.recentFailLogs) ? data.recentFailLogs.slice(0, 8) : []
  } catch (e) {
    // 统一拦截器已提示错误，保留现有安全空态
  } finally {
    loading.value = false
    await nextTick()
    renderAllCharts()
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
            `<div>归档率：${formatPercent(row.archiveRate)}% · 高风险：${Number(row.highRiskCount || 0)}</div>`,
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
        axisLine: { lineStyle: { color: '#e2e8f0' } }
      },
      yAxis: [
        {
          type: 'value',
          name: '病历数',
          minInterval: 1,
          nameTextStyle: { color: '#8c9bad', fontSize: 11 },
          splitLine: { lineStyle: { type: 'dashed', color: '#edf2f7' } }
        },
        {
          type: 'value',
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
          itemStyle: { color: '#4f46e5', borderRadius: [4, 4, 0, 0] },
          data: recordCounts
        },
        {
          name: '平均质控分',
          type: 'line',
          yAxisIndex: 1,
          connectNulls: false,
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          lineStyle: { width: 2.5, color: '#0d9488' },
          itemStyle: { color: '#0d9488' },
          data: avgScores
        }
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
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        formatter: (params) => {
          const idx = params?.[0]?.dataIndex ?? 0
          const row = list[idx] || {}
          const sourceText = row.issueSource === 'RULE' ? '规则引擎 (RULE)' : row.issueSource === 'AI' ? 'AI 识别 (AI)' : escapeHtml(row.issueSource || '-')
          return [
            `<div style="font-weight:600;margin-bottom:4px">${escapeHtml(row.title || '-')}</div>`,
            `<div>规则编码：<span style="font-family:monospace">${escapeHtml(row.ruleCode || '-')}</span></div>`,
            `<div>来源：${sourceText} · 严重度：<b>${escapeHtml(row.severity || '-')}</b></div>`,
            `<div>总命中：<b>${Number(row.totalCount || 0)}</b> 次</div>`,
            `<div>未处置 (OPEN)：<b style="color:#cf1322">${Number(row.openCount || 0)}</b> 次</div>`
          ].join('')
        }
      },
      legend: {
        top: 0,
        itemWidth: 12,
        itemHeight: 10,
        textStyle: { fontSize: 12, color: '#5c6b7f' }
      },
      grid: { left: 108, right: 56, top: 34, bottom: 26 },
      xAxis: {
        type: 'value',
        minInterval: 1,
        max: Math.ceil(maxVal * 1.18),
        splitLine: { lineStyle: { type: 'dashed', color: '#edf2f7' } },
        axisLabel: { fontSize: 11, color: '#5c6b7f' }
      },
      yAxis: {
        type: 'category',
        data: labels,
        axisLine: { lineStyle: { color: '#e2e8f0' } },
        axisTick: { show: false },
        axisLabel: { fontSize: 11, color: '#334155' }
      },
      series: [
        {
          name: '总命中',
          type: 'bar',
          barMaxWidth: 18,
          itemStyle: { color: '#c7d2fe', borderRadius: [0, 4, 4, 0] },
          label: {
            show: true,
            position: 'right',
            fontSize: 11,
            color: '#475569',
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
          barMaxWidth: 18,
          barGap: '-100%',
          itemStyle: { color: '#e11d48', borderRadius: [0, 4, 4, 0] },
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
        axisLine: { lineStyle: { color: '#e2e8f0' } }
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { type: 'dashed', color: '#edf2f7' } },
        axisLabel: { fontSize: 11, color: '#5c6b7f' }
      },
      series: [
        {
          name: '生成报告',
          type: 'line',
          smooth: true,
          symbolSize: 6,
          lineStyle: { width: 2.5, color: '#4f46e5' },
          itemStyle: { color: '#4f46e5' },
          areaStyle: { color: '#4f46e5', opacity: 0.1 },
          data: list.map((item) => Number(item.analysisCount || 0))
        },
        {
          name: 'AI 问答',
          type: 'line',
          smooth: true,
          symbolSize: 6,
          lineStyle: { width: 2.2, color: '#0891b2' },
          itemStyle: { color: '#0891b2' },
          data: list.map((item) => Number(item.chatCount || 0))
        },
        {
          name: '失败日志',
          type: 'line',
          smooth: true,
          symbolSize: 6,
          lineStyle: { width: 2.2, color: '#cf1322' },
          itemStyle: { color: '#cf1322' },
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
  font-size: 19px;
  font-weight: 700;
  color: #161b2e;
}

.dashboard-subtitle {
  font-size: 13px;
  color: var(--text-muted);
}

.stat-period-badge {
  font-size: 12px;
  color: #4f46e5;
  background: #eef2ff;
  border: 1px solid #c7d2fe;
  border-radius: 999px;
  padding: 3px 10px;
}

/* KPI 卡片 */
.kpi-card {
  background: #ffffff;
  border-radius: 10px;
  border: 1px solid #eef0f6;
  box-shadow: 0 2px 8px rgba(22, 27, 46, 0.05);
  padding: 18px 16px;
  margin-bottom: 14px;
  display: flex;
  align-items: center;
  gap: 14px;
  cursor: pointer;
  transition: transform 0.18s ease, box-shadow 0.18s ease, border-color 0.18s ease;
}

.kpi-card:hover,
.kpi-card:focus-visible {
  transform: translateY(-2px);
  border-color: #c7d2fe;
  box-shadow: 0 8px 20px rgba(79, 70, 229, 0.12);
  outline: none;
}

.kpi-icon {
  width: 50px;
  height: 50px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.icon-indigo {
  background: #eef2ff;
  color: #4f46e5;
}

.icon-teal {
  background: #f0fdfa;
  color: #0f766e;
}

.icon-blue {
  background: #eff6ff;
  color: #1d4ed8;
}

.icon-danger {
  background: #fff1f0;
  color: #cf1322;
}

.kpi-body {
  min-width: 0;
  flex: 1;
}

.kpi-label {
  font-size: 13px;
  color: #5c6b7f;
  font-weight: 500;
}

.kpi-value {
  font-size: 28px;
  font-weight: 700;
  line-height: 1.25;
  margin: 3px 0;
  white-space: nowrap;
}

.kpi-value-denom {
  font-size: 18px;
  font-weight: 600;
  color: #94a3b8;
  margin-left: 2px;
}

.kpi-value-meta {
  font-size: 12px;
  font-weight: 500;
  color: #64748b;
  margin-left: 6px;
}

.kpi-value-rate {
  font-size: 14px;
  font-weight: 600;
  color: #e11d48;
  background: #fff1f2;
  border-radius: 6px;
  padding: 1px 6px;
  margin-left: 6px;
  vertical-align: middle;
}

.kpi-sub {
  font-size: 12px;
  color: #8c9bad;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.text-indigo {
  color: #4f46e5;
}

.text-teal {
  color: #0f766e;
}

.text-blue {
  color: #1d4ed8;
}

.text-danger {
  color: #cf1322;
}

.text-muted {
  color: #94a3b8;
}

/* 运行状态与快捷操作条 */
.runtime-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 16px;
  background: #ffffff;
  border: 1px solid #eef0f6;
  border-left: 4px solid var(--admin-accent, #4f46e5);
  border-radius: 10px;
  padding: 12px 18px;
  margin-bottom: 16px;
  box-shadow: 0 2px 8px rgba(22, 27, 46, 0.04);
}

.runtime-status-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 14px;
}

.runtime-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.runtime-label {
  color: #8c9bad;
}

.runtime-value {
  color: #1f2d3d;
  font-weight: 600;
}

.highlight-indigo {
  color: #4f46e5;
}

.runtime-divider {
  width: 1px;
  height: 16px;
  background: #e2e8f0;
}

.runtime-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.btn-indigo {
  --el-button-bg-color: var(--admin-accent, #4f46e5);
  --el-button-border-color: var(--admin-accent, #4f46e5);
  --el-button-hover-bg-color: #6366f1;
  --el-button-hover-border-color: #6366f1;
  --el-button-active-bg-color: #4338ca;
  --el-button-active-border-color: #4338ca;
}

.action-badge {
  display: inline-flex;
}

/* 图表卡片 */
.chart-row {
  margin-bottom: 2px;
}

.chart-card {
  background: #ffffff;
  border: 1px solid #eef0f6;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(22, 27, 46, 0.05);
  padding: 16px 16px 12px;
  height: 344px;
  margin-bottom: 16px;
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
  font-size: 15px;
  font-weight: 600;
  color: #161b2e;
}

.chart-tip {
  font-size: 12px;
  color: #8c9bad;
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
  background: #ffffff;
  border: 1px solid #eef0f6;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(22, 27, 46, 0.05);
  padding: 16px 18px 18px;
  margin-bottom: 14px;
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
  font-size: 15px;
  font-weight: 600;
  color: #161b2e;
}

.panel-tip {
  font-size: 12px;
  color: #8c9bad;
  margin-left: 4px;
}

.link-indigo {
  color: var(--admin-accent, #4f46e5);
}

.doctor-cell {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.doctor-name {
  font-weight: 500;
  color: #1f2d3d;
}

.doctor-username {
  font-size: 11px;
  color: #8c9bad;
  font-family: Consolas, Monaco, 'Courier New', monospace;
}

.mono-text {
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
  color: #334155;
}

.error-snippet {
  color: #cf1322;
  font-size: 12px;
}

.dashboard-footnote {
  font-size: 12px;
  color: #8c9bad;
  text-align: right;
  padding: 2px 4px 8px;
}

@media (max-width: 768px) {
  .runtime-divider {
    display: none;
  }
  .kpi-value {
    font-size: 24px;
  }
}
</style>
