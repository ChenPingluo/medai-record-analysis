<template>
  <div class="workbench-page" v-loading="loading">
    <!-- 第 1 行：4 张核心 KPI 卡片 -->
    <el-row :gutter="16">
      <el-col :xs="12" :sm="12" :md="6">
        <div class="kpi-card" @click="goRecords({ status: 'DRAFT' })">
          <div class="kpi-icon icon-blue">
            <el-icon :size="26"><DocumentAdd /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">待分析病历</div>
            <div class="kpi-value text-blue">{{ overview.draftCount }}</div>
            <div class="kpi-sub">DRAFT 草稿待发起智能分析</div>
          </div>
        </div>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <div class="kpi-card" @click="goRecords({ status: 'PENDING_REVIEW' })">
          <div class="kpi-icon icon-orange">
            <el-icon :size="26"><Clock /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">待复核病历</div>
            <div class="kpi-value text-orange">{{ overview.pendingReviewCount }}</div>
            <div class="kpi-sub">PENDING_REVIEW 待医生把关</div>
          </div>
        </div>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <div class="kpi-card" @click="goRecords({ riskLevel: 'HIGH' })">
          <div class="kpi-icon icon-red">
            <el-icon :size="26"><WarningFilled /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">高风险预警</div>
            <div class="kpi-value text-red">{{ overview.highRiskCount }}</div>
            <div class="kpi-sub">HIGH 高危病情重点关注</div>
          </div>
        </div>
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <div class="kpi-card" @click="goRecords({ status: 'REVIEWED' })">
          <div class="kpi-icon icon-green">
            <el-icon :size="26"><CircleCheckFilled /></el-icon>
          </div>
          <div class="kpi-body">
            <div class="kpi-label">累计已归档</div>
            <div class="kpi-value text-green">{{ overview.reviewedCount }}</div>
            <div class="kpi-sub">REVIEWED 已完成质控复核</div>
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 辅助汇总信息条 -->
    <div class="aux-summary-bar">
      <div class="aux-item">
        <span class="aux-label">患者档案总数：</span>
        <strong class="aux-value">{{ overview.totalPatients }}</strong> 人
      </div>
      <div class="aux-divider"></div>
      <div class="aux-item">
        <span class="aux-label">病历总数：</span>
        <strong class="aux-value">{{ overview.totalRecords }}</strong> 份
      </div>
      <div class="aux-divider"></div>
      <div class="aux-item">
        <span class="aux-label">平均质控得分：</span>
        <strong class="aux-value text-primary">{{ overview.avgQcScore }}</strong> 分
      </div>
      <div class="aux-spacer"></div>
      <el-button link type="primary" size="small" @click="loadStats">
        <el-icon><Refresh /></el-icon><span style="margin-left: 4px">刷新统计</span>
      </el-button>
    </div>

    <!-- 第 2 行：3 个 ECharts 图表 -->
    <el-row :gutter="16" class="chart-row">
      <el-col :xs="24" :sm="24" :md="8">
        <div class="chart-card">
          <div class="chart-title">风险等级分布</div>
          <div ref="riskChartRef" class="chart-box"></div>
        </div>
      </el-col>
      <el-col :xs="24" :sm="24" :md="8">
        <div class="chart-card">
          <div class="chart-title">各科室病历量统计</div>
          <div ref="deptChartRef" class="chart-box"></div>
        </div>
      </el-col>
      <el-col :xs="24" :sm="24" :md="8">
        <div class="chart-card">
          <div class="chart-title">近 7 日病历与分析趋势</div>
          <div ref="trendChartRef" class="chart-box"></div>
        </div>
      </el-col>
    </el-row>

    <!-- 第 3 行：待处理与高风险病历快捷表格 -->
    <div class="todo-card">
      <div class="todo-header">
        <div>
          <span class="todo-title">待处理与高风险病历</span>
          <span class="todo-tip">（优先展示高危、待复核及待分析病历前 8 条）</span>
        </div>
        <el-button link type="primary" @click="router.push('/records')">
          查看全部<el-icon class="el-icon--right"><ArrowRight /></el-icon>
        </el-button>
      </div>

      <el-table :data="todoRecords" style="width: 100%" empty-text="暂无待处理病历，工作已全部完成">
        <el-table-column prop="recordNo" label="病历号" min-width="145" />
        <el-table-column prop="title" label="病历标题" min-width="210" show-overflow-tooltip />
        <el-table-column prop="patientName" label="患者姓名" min-width="100" />
        <el-table-column prop="department" label="科室" min-width="120" show-overflow-tooltip />
        <el-table-column label="最新风险" width="100" align="center">
          <template #default="{ row }">
            <risk-tag :level="row.latestRiskLevel" />
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <status-tag :status="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" align="center" fixed="right">
          <template #default="{ row }">
            <el-button
              :type="todoAction(row).btnType"
              size="small"
              :link="todoAction(row).link"
              @click="goTodo(row)"
            >
              {{ todoAction(row).label }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts/core'
import { PieChart, BarChart, LineChart } from 'echarts/charts'
import { TooltipComponent, LegendComponent, GridComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getWorkbenchStats } from '../api/stats'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'

// 按需注册 ECharts 模块，显著减小工作台分包体积
echarts.use([
  PieChart,
  BarChart,
  LineChart,
  TooltipComponent,
  LegendComponent,
  GridComponent,
  CanvasRenderer
])

const router = useRouter()
const loading = ref(false)

const defaultOverview = () => ({
  totalPatients: 0,
  totalRecords: 0,
  draftCount: 0,
  pendingReviewCount: 0,
  reviewedCount: 0,
  highRiskCount: 0,
  avgQcScore: 100
})

const overview = ref(defaultOverview())
const riskDistribution = ref([])
const departmentStats = ref([])
const dailyTrend = ref([])
const todoRecords = ref([])

// ECharts DOM 引用与实例（实例不用 ref 包裹避免深层响应式开销）
const riskChartRef = ref(null)
const deptChartRef = ref(null)
const trendChartRef = ref(null)
let riskChart = null
let deptChart = null
let trendChart = null

const RISK_COLORS = { 高风险: '#cf1322', 中风险: '#fa8c16', 低风险: '#52c41a' }

onMounted(() => {
  initCharts()
  window.addEventListener('resize', handleResize)
  loadStats()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  if (riskChart) {
    riskChart.dispose()
    riskChart = null
  }
  if (deptChart) {
    deptChart.dispose()
    deptChart = null
  }
  if (trendChart) {
    trendChart.dispose()
    trendChart = null
  }
})

function initCharts() {
  if (riskChartRef.value) {
    riskChart = echarts.init(riskChartRef.value)
  }
  if (deptChartRef.value) {
    deptChart = echarts.init(deptChartRef.value)
  }
  if (trendChartRef.value) {
    trendChart = echarts.init(trendChartRef.value)
  }
  renderCharts()
}

function handleResize() {
  if (riskChart) riskChart.resize()
  if (deptChart) deptChart.resize()
  if (trendChart) trendChart.resize()
}

async function loadStats() {
  loading.value = true
  try {
    const data = await getWorkbenchStats()
    overview.value = { ...defaultOverview(), ...(data?.overview || {}) }
    riskDistribution.value = Array.isArray(data?.riskDistribution) ? data.riskDistribution : []
    departmentStats.value = Array.isArray(data?.departmentStats) ? data.departmentStats : []
    dailyTrend.value = Array.isArray(data?.dailyTrend) ? data.dailyTrend : []
    todoRecords.value = Array.isArray(data?.todoRecords) ? data.todoRecords : []
    renderCharts()
  } catch (e) {
    // 全局拦截器已提示错误，保持已有默认空态不白屏
  } finally {
    loading.value = false
  }
}

function renderCharts() {
  if (riskChart) {
    const pieData = (riskDistribution.value.length
      ? riskDistribution.value
      : [
          { label: '高风险', count: 0 },
          { label: '中风险', count: 0 },
          { label: '低风险', count: 0 }
        ]
    ).map((item) => ({
      name: item.label,
      value: item.count,
      itemStyle: { color: RISK_COLORS[item.label] || '#1677ff' }
    }))
    riskChart.setOption(
      {
        tooltip: { trigger: 'item', formatter: '{b}: {c} 份 ({d}%)' },
        legend: { bottom: 4, itemWidth: 12, itemHeight: 12, textStyle: { fontSize: 12 } },
        series: [
          {
            name: '风险等级',
            type: 'pie',
            radius: ['45%', '70%'],
            center: ['50%', '44%'],
            avoidLabelOverlap: true,
            label: { show: true, formatter: '{b}\n{c}份', fontSize: 11, color: '#455366' },
            labelLine: { length: 10, length2: 8 },
            data: pieData
          }
        ]
      },
      true
    )
  }

  if (deptChart) {
    const names = departmentStats.value.map((d) => d.department)
    deptChart.setOption(
      {
        tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
        legend: { top: 0, itemWidth: 14, itemHeight: 10, textStyle: { fontSize: 12 } },
        grid: { left: 36, right: 16, top: 36, bottom: 48 },
        xAxis: {
          type: 'category',
          data: names,
          axisLabel: { interval: 0, rotate: names.length > 4 ? 20 : 0, fontSize: 11, color: '#455366' }
        },
        yAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { type: 'dashed' } } },
        series: [
          {
            name: '病历数',
            type: 'bar',
            barMaxWidth: 28,
            itemStyle: { color: '#1677ff', borderRadius: [4, 4, 0, 0] },
            data: departmentStats.value.map((d) => d.recordCount)
          },
          {
            name: '高风险数',
            type: 'bar',
            barMaxWidth: 28,
            itemStyle: { color: '#cf1322', borderRadius: [4, 4, 0, 0] },
            data: departmentStats.value.map((d) => d.highRiskCount)
          }
        ]
      },
      true
    )
  }

  if (trendChart) {
    const dates = dailyTrend.value.map((d) => String(d.date || '').slice(5))
    trendChart.setOption(
      {
        tooltip: { trigger: 'axis' },
        legend: { top: 0, itemWidth: 14, itemHeight: 10, textStyle: { fontSize: 12 } },
        grid: { left: 32, right: 20, top: 36, bottom: 30 },
        xAxis: {
          type: 'category',
          boundaryGap: false,
          data: dates,
          axisLabel: { fontSize: 11, color: '#455366' }
        },
        yAxis: { type: 'value', minInterval: 1, splitLine: { lineStyle: { type: 'dashed' } } },
        series: [
          {
            name: '新增病历',
            type: 'line',
            smooth: true,
            symbolSize: 6,
            lineStyle: { width: 2.5, color: '#1677ff' },
            itemStyle: { color: '#1677ff' },
            areaStyle: { color: '#1677ff', opacity: 0.14 },
            data: dailyTrend.value.map((d) => d.recordCount)
          },
          {
            name: '智能分析',
            type: 'line',
            smooth: true,
            symbolSize: 6,
            lineStyle: { width: 2.5, color: '#13c2c2' },
            itemStyle: { color: '#13c2c2' },
            areaStyle: { color: '#13c2c2', opacity: 0.1 },
            data: dailyTrend.value.map((d) => d.analysisCount)
          }
        ]
      },
      true
    )
  }
}

function goRecords(query) {
  router.push({ path: '/records', query })
}

function todoAction(row) {
  if (row.status === 'DRAFT' || row.status === 'FAILED') {
    return { label: '去分析', btnType: 'primary', link: false }
  }
  if (row.status === 'PENDING_REVIEW') {
    return { label: '去复核', btnType: 'warning', link: false }
  }
  return { label: '查看报告', btnType: 'primary', link: true }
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
}

.kpi-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 20px 18px;
  margin-bottom: 14px;
  display: flex;
  align-items: center;
  gap: 16px;
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease;
}

.kpi-card:hover {
  transform: translateY(-3px);
  box-shadow: 0 6px 18px rgba(15, 31, 56, 0.12);
}

.kpi-icon {
  width: 56px;
  height: 56px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.icon-blue {
  background: #e6f4ff;
  color: #1677ff;
}

.icon-orange {
  background: #fff7e6;
  color: #d46b08;
}

.icon-red {
  background: #fff1f0;
  color: #cf1322;
}

.icon-green {
  background: #f6ffed;
  color: #389e0d;
}

.kpi-body {
  min-width: 0;
}

.kpi-label {
  font-size: 14px;
  color: #5c6b7f;
  font-weight: 500;
}

.kpi-value {
  font-size: 32px;
  font-weight: 700;
  line-height: 1.25;
  margin: 2px 0;
}

.kpi-sub {
  font-size: 11.5px;
  color: #8c9bad;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.text-blue {
  color: #1677ff;
}

.text-orange {
  color: #d46b08;
}

.text-red {
  color: #cf1322;
}

.text-green {
  color: #389e0d;
}

.text-primary {
  color: #1677ff;
}

.aux-summary-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  background: #ffffff;
  border-radius: 10px;
  padding: 10px 18px;
  margin-bottom: 16px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.04);
  font-size: 13px;
  color: #5c6b7f;
}

.aux-label {
  color: #8c9bad;
}

.aux-value {
  font-size: 16px;
  color: #1f2d3d;
  margin-right: 3px;
}

.aux-divider {
  width: 1px;
  height: 16px;
  background: #e8ecf2;
}

.aux-spacer {
  flex: 1;
}

.chart-row {
  margin-bottom: 2px;
}

.chart-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 16px 16px 12px;
  height: 340px;
  margin-bottom: 16px;
}

.chart-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2d3d;
  margin-bottom: 6px;
}

.chart-box {
  width: 100%;
  height: 280px;
}

.todo-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 16px 20px 20px;
}

.todo-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.todo-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}

.todo-tip {
  font-size: 12px;
  color: #8c9bad;
  margin-left: 6px;
}

@media (max-width: 768px) {
  .kpi-sub {
    display: none;
  }
  .aux-divider {
    display: none;
  }
}
</style>
