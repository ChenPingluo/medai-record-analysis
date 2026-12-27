<template>
  <div class="report-history-root" :class="{ 'is-print-ready': !!printData }">
    <!-- 屏幕展示部分（进入专项打印时隐藏） -->
    <div class="report-history-screen">
      <!-- 筛选条卡片 -->
      <div class="filter-card">
        <el-form :inline="true" :model="queryForm" class="filter-form" @submit.prevent>
          <el-form-item label="关键字">
            <el-input
              v-model="queryForm.keyword"
              placeholder="病历编号 / 病历标题"
              clearable
              style="width: 210px"
              @keyup.enter="handleSearch"
              @clear="handleSearch"
            />
          </el-form-item>
          <el-form-item label="风险等级">
            <el-select
              v-model="queryForm.riskLevel"
              placeholder="全部风险"
              clearable
              style="width: 140px"
              @change="handleSearch"
            >
              <el-option label="高风险 (HIGH)" value="HIGH" />
              <el-option label="中风险 (MEDIUM)" value="MEDIUM" />
              <el-option label="低风险 (LOW)" value="LOW" />
            </el-select>
          </el-form-item>
          <el-form-item label="报告状态">
            <el-select
              v-model="queryForm.status"
              placeholder="全部状态"
              clearable
              style="width: 150px"
              @change="handleSearch"
            >
              <el-option label="待复核（仅当前有效）" value="PENDING_REVIEW" />
              <el-option label="已归档" value="REVIEWED" />
              <el-option label="已替代" value="SUPERSEDED" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
            <el-button @click="handleReset">重置</el-button>
          </el-form-item>
        </el-form>
      </div>

      <!-- 历史报告台账表 -->
      <div class="table-card">
        <div class="table-header">
          <div class="table-title">历史分析报告台账</div>
          <div class="table-tip">提示：非管理员仅展示本人名下病历的分析报告；重新分析或修订病历正文后，未归档的旧报告将自动标记为“已替代”（已归档报告永久保留）。</div>
        </div>

        <el-table :data="reportList" v-loading="loading" style="width: 100%" border stripe>
          <el-table-column prop="recordNo" label="病历号" min-width="142" show-overflow-tooltip />
          <el-table-column prop="recordTitle" label="病历标题" min-width="190" show-overflow-tooltip />
          <el-table-column prop="patientName" label="患者姓名" width="95" show-overflow-tooltip />
          <el-table-column label="版本" width="76" align="center">
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="row.status === 'SUPERSEDED' ? 'info' : 'primary'"
                effect="plain"
              >
                v{{ row.versionNo ?? 1 }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="来源" width="112" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.source === 'MOCK'" size="small" class="mock-source-tag">Mock 演示</el-tag>
              <el-tag v-else size="small" type="success">DeepSeek 实时</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="风险等级" width="92" align="center">
            <template #default="{ row }">
              <risk-tag :level="row.riskLevel" />
            </template>
          </el-table-column>
          <el-table-column label="质控分" width="82" align="center">
            <template #default="{ row }">
              <span class="score-text" :class="scoreClass(row.qcSummaryScore)">
                {{ row.qcSummaryScore ?? '-' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="报告状态" width="96" align="center">
            <template #default="{ row }">
              <status-tag :status="row.status" />
            </template>
          </el-table-column>
          <el-table-column label="复核医生" width="98" align="center">
            <template #default="{ row }">
              {{ row.reviewedByName || '-' }}
            </template>
          </el-table-column>
          <el-table-column label="耗时" width="82" align="center">
            <template #default="{ row }">
              {{ formatDuration(row.durationMs) }}
            </template>
          </el-table-column>
          <el-table-column prop="createdAt" label="生成时间" width="162" show-overflow-tooltip>
            <template #default="{ row }">
              {{ formatTime(row.createdAt) }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="330" fixed="right" align="center">
            <template #default="{ row }">
              <div class="op-btns">
                <el-button link type="primary" size="small" @click="goDetail(row)">查看详情</el-button>
                <el-button
                  v-if="row.reviewable"
                  link
                  type="warning"
                  size="small"
                  class="bold-link"
                  @click="goReview(row)"
                >
                  进入复核
                </el-button>
                <el-button
                  v-else-if="row.status === 'REVIEWED'"
                  link
                  type="success"
                  size="small"
                  @click="goReview(row)"
                >
                  查看复核
                </el-button>
                <el-button
                  link
                  type="primary"
                  size="small"
                  :loading="exportingId === row.reportId"
                  @click="downloadMarkdown(row)"
                >
                  导出 Markdown
                </el-button>
                <el-button
                  link
                  type="info"
                  size="small"
                  :loading="printingId === row.reportId"
                  @click="printPdf(row)"
                >
                  打印 PDF
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-bar">
          <el-pagination
            v-model:current-page="pagination.pageNum"
            v-model:page-size="pagination.pageSize"
            :total="pagination.total"
            :page-sizes="[10, 20, 50, 100]"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @size-change="handleSizeChange"
            @current-change="handlePageChange"
          />
        </div>
      </div>
    </div>

    <!-- 专项打印报告容器（仅 @media print 下显示） -->
    <div v-if="printData" class="print-report-area">
      <div class="print-header">
        <h1>智能病历分析与质控报告</h1>
        <div class="print-sub">智能病历分析与质控系统 · 临床辅助分析报告单</div>
      </div>

      <table class="print-table meta-table">
        <tbody>
          <tr>
            <th>病历编号</th>
            <td>{{ printData.recordNo }}</td>
            <th>报告编号</th>
            <td>#{{ printData.reportId }}</td>
          </tr>
          <tr>
            <th>病历标题</th>
            <td colspan="3">{{ printData.recordTitle }}</td>
          </tr>
          <tr>
            <th>患者姓名</th>
            <td>{{ printData.patientName }}</td>
            <th>性别 / 年龄</th>
            <td>{{ printData.patientGender }} / {{ printData.patientAge }}</td>
          </tr>
          <tr>
            <th>病历版本</th>
            <td>v{{ printData.versionNo }}</td>
            <th>风险等级 / 质控分</th>
            <td>{{ printData.riskLabel }} / {{ printData.qcSummaryScore }} 分</td>
          </tr>
          <tr>
            <th>分析来源</th>
            <td>{{ printData.sourceLabel }}</td>
            <th>报告状态</th>
            <td>{{ printData.statusLabel }}</td>
          </tr>
          <tr>
            <th>生成时间</th>
            <td>{{ printData.createdAt }}</td>
            <th>分析耗时</th>
            <td>{{ printData.durationText }}</td>
          </tr>
          <tr>
            <th>档案过敏史</th>
            <td colspan="3">{{ printData.allergyHistory }}</td>
          </tr>
        </tbody>
      </table>

      <div class="print-section">
        <h3>一、综合风险判定与病情摘要</h3>
        <p><strong>风险判定依据：</strong>{{ printData.riskReason }}</p>
        <p><strong>病情摘要：</strong>{{ printData.summary }}</p>
      </div>

      <div class="print-section">
        <h3>二、病历结构化关键信息</h3>
        <table class="print-table">
          <tbody>
            <tr>
              <th style="width: 110px">主诉</th>
              <td>{{ printData.chiefComplaint }}</td>
            </tr>
            <tr>
              <th>核心症状</th>
              <td>{{ printData.symptomsText }}</td>
            </tr>
            <tr>
              <th>既往史</th>
              <td>{{ printData.pastHistoryText }}</td>
            </tr>
            <tr>
              <th>过敏史</th>
              <td>{{ printData.structuredAllergy }}</td>
            </tr>
          </tbody>
        </table>
        <h4>异常指标与体征</h4>
        <table class="print-table">
          <thead>
            <tr>
              <th style="width: 28%">指标名称</th>
              <th style="width: 34%">数值/表现</th>
              <th style="width: 38%">临床意义</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(item, idx) in printData.indicators" :key="idx">
              <td>{{ item.name }}</td>
              <td>{{ item.value }}</td>
              <td>{{ item.interpretation }}</td>
            </tr>
            <tr v-if="!printData.indicators.length">
              <td colspan="3">无明确异常指标记录</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="print-section">
        <h3>三、疑似诊断参考</h3>
        <ol class="print-list">
          <li v-for="(d, idx) in printData.diagnoses" :key="idx">
            <strong>{{ d.name }}</strong>（置信度：{{ d.confidence }}） —— 诊断依据：{{ d.basis }}
          </li>
          <li v-if="!printData.diagnoses.length">暂无明确疑似诊断参考</li>
        </ol>
      </div>

      <div class="print-section">
        <h3>四、临床辅助建议</h3>
        <p><strong>1. 进一步检查：</strong>{{ printData.furtherExamsText }}</p>
        <p><strong>2. 用药注意事项：</strong>{{ printData.medicationNotesText }}</p>
        <p><strong>3. 随访建议：</strong>{{ printData.followUpText }}</p>
      </div>

      <div class="print-section">
        <h3>五、病历质控问题与处置情况</h3>
        <table class="print-table">
          <thead>
            <tr>
              <th style="width: 34px">序号</th>
              <th style="width: 62px">严重度</th>
              <th style="width: 68px">来源</th>
              <th>问题与说明</th>
              <th style="width: 80px">处置状态</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(q, idx) in printData.qcIssues" :key="idx">
              <td>{{ idx + 1 }}</td>
              <td>{{ q.severityLabel }}</td>
              <td>{{ q.sourceLabel }}</td>
              <td>
                <strong>{{ q.title }}</strong><br />
                <span>{{ q.description }}</span>
                <div v-if="q.handleNote" class="print-note">备注：{{ q.handleNote }}</div>
              </td>
              <td>{{ q.handleLabel }}</td>
            </tr>
            <tr v-if="!printData.qcIssues.length">
              <td colspan="5">本次分析未检出质控缺陷</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="printData.hasReview" class="print-section">
        <h3>六、医生人工复核意见</h3>
        <p><strong>复核医生：</strong>{{ printData.reviewedByName }}　<strong>复核时间：</strong>{{ printData.reviewedAt }}</p>
        <p><strong>复核意见：</strong>{{ printData.doctorComment || '无' }}</p>
        <template v-if="printData.revised">
          <p v-if="printData.revised.finalDiagnosis"><strong>修正后最终诊断：</strong>{{ printData.revised.finalDiagnosis }}</p>
          <p v-if="printData.revised.riskLevelOverride"><strong>风险等级调整参考：</strong>{{ printData.revised.riskLevelOverride }}</p>
          <p v-if="printData.revised.clinicalNotes"><strong>补充临床备注：</strong>{{ printData.revised.clinicalNotes }}</p>
        </template>
        <p class="print-note">注：医生人工修正内容独立保存，AI 原始分析结论完整保留未覆盖。</p>
      </div>

      <div class="print-footer">
        免责声明：本报告由 AI 辅助生成，仅供临床参考，不能替代执业医师的最终诊断与处方决策。
      </div>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  getReportDetail,
  listQcIssues,
  pageReports,
  exportMarkdown
} from '../api/review'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'

const router = useRouter()
const loading = ref(false)
const reportList = ref([])
const exportingId = ref(null)
const printingId = ref(null)
const printData = ref(null)

const queryForm = reactive({
  keyword: '',
  riskLevel: '',
  status: ''
})

const pagination = reactive({
  pageNum: 1,
  pageSize: 10,
  total: 0
})

onMounted(() => {
  loadReports()
})

async function loadReports() {
  loading.value = true
  try {
    const params = {
      pageNum: pagination.pageNum,
      pageSize: pagination.pageSize
    }
    if (queryForm.keyword && queryForm.keyword.trim()) {
      params.keyword = queryForm.keyword.trim()
    }
    if (queryForm.riskLevel) params.riskLevel = queryForm.riskLevel
    if (queryForm.status) params.status = queryForm.status

    const data = await pageReports(params)
    reportList.value = Array.isArray(data?.list) ? data.list : []
    pagination.total = Number(data?.total ?? 0)
    pagination.pageNum = Number(data?.pageNum ?? pagination.pageNum)
    pagination.pageSize = Number(data?.pageSize ?? pagination.pageSize)
  } catch (e) {
    // 全局拦截器已弹出错误提示
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pagination.pageNum = 1
  loadReports()
}

function handleReset() {
  queryForm.keyword = ''
  queryForm.riskLevel = ''
  queryForm.status = ''
  pagination.pageNum = 1
  pagination.pageSize = 10
  loadReports()
}

function handlePageChange(page) {
  pagination.pageNum = page
  loadReports()
}

function handleSizeChange(size) {
  pagination.pageSize = size
  pagination.pageNum = 1
  loadReports()
}

function goDetail(row) {
  router.push(`/records/${row.recordId}/analysis?reportId=${row.reportId}`)
}

function goReview(row) {
  router.push(`/reports/${row.reportId}/review`)
}

async function downloadMarkdown(row) {
  if (exportingId.value !== null) return
  exportingId.value = row.reportId
  try {
    const data = await exportMarkdown(row.reportId)
    const content = data?.content || ''
    const fileName = data?.fileName || `${row.recordNo || 'report'}_分析报告.md`
    const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    setTimeout(() => URL.revokeObjectURL(url), 1000)
    ElMessage.success('Markdown 报告已导出')
  } catch (e) {
    ElMessage.error((e && e.message) || '导出 Markdown 失败')
  } finally {
    exportingId.value = null
  }
}

async function printPdf(row) {
  if (printingId.value !== null) return
  printingId.value = row.reportId
  try {
    const detail = await getReportDetail(row.reportId)
    let issues = Array.isArray(detail?.qcIssues) ? detail.qcIssues : []
    try {
      const list = await listQcIssues(row.reportId)
      if (Array.isArray(list)) issues = list
    } catch (e) {
      // 使用报告详情中携带的 qcIssues 兜底
    }
    printData.value = buildPrintData(detail || {}, issues)
    await nextTick()
    // 确保浏览器完成打印样式布局后再唤起打印对话框
    setTimeout(() => {
      window.print()
    }, 80)
  } catch (err) {
    ElMessage.error((err && err.message) || '加载打印报告数据失败')
  } finally {
    printingId.value = null
  }
}

// ==================== 格式化辅助方法 ====================

function scoreClass(score) {
  if (score === null || score === undefined) return ''
  if (score >= 90) return 'score-good-text'
  if (score >= 75) return 'score-warn-text'
  return 'score-bad-text'
}

function formatDuration(ms) {
  if (ms === null || ms === undefined) return '-'
  return (Number(ms) / 1000).toFixed(2) + 's'
}

function formatTime(val) {
  return val ? String(val).replace('T', ' ').slice(0, 19) : '-'
}

function genderLabel(g) {
  if (g === 'MALE') return '男'
  if (g === 'FEMALE') return '女'
  return '未知'
}

function riskLabel(r) {
  if (r === 'HIGH') return '高风险 (HIGH)'
  if (r === 'MEDIUM') return '中风险 (MEDIUM)'
  if (r === 'LOW') return '低风险 (LOW)'
  return '未评估'
}

function statusLabel(s) {
  const map = { PENDING_REVIEW: '待复核', REVIEWED: '已复核归档', SUPERSEDED: '已替代' }
  return map[s] || s || '-'
}

function handleLabel(s) {
  const map = { OPEN: '待处理', CONFIRMED: '已确认', IGNORED: '已忽略', FIXED: '已修订' }
  return map[s] || s || '待处理'
}

function fieldText(node, fallback = '未提及') {
  if (!node) return fallback
  if (typeof node === 'string') return node || fallback
  if (typeof node === 'object' && node.value) return String(node.value)
  return fallback
}

function listFieldText(arr) {
  if (!Array.isArray(arr) || arr.length === 0) return '未提及'
  const items = arr.map((it) => fieldText(it, '')).filter(Boolean)
  return items.length ? items.join('；') : '未提及'
}

function stringArrText(arr) {
  if (!Array.isArray(arr) || arr.length === 0) return '暂无'
  return arr.map((s) => String(s)).join('；')
}

function buildPrintData(detail, issues) {
  const st = detail.structured || {}
  const sug = detail.suggestions || {}
  let revised = detail.revisedStructured
  if (typeof revised === 'string') {
    try {
      revised = JSON.parse(revised)
    } catch (e) {
      revised = null
    }
  }
  if (revised && typeof revised !== 'object') {
    revised = null
  }
  return {
    reportId: detail.reportId,
    recordNo: detail.recordNo || '-',
    recordTitle: detail.recordTitle || '-',
    versionNo: detail.versionNo ?? 1,
    patientName: detail.patient?.name || '未知患者',
    patientGender: genderLabel(detail.patient?.gender),
    patientAge: detail.patient?.age != null ? detail.patient.age + ' 岁' : '-',
    allergyHistory: detail.patient?.allergyHistory || '未记录',
    riskLabel: riskLabel(detail.riskLevel),
    qcSummaryScore: detail.qcSummaryScore ?? 100,
    sourceLabel: detail.source === 'MOCK' ? 'Mock 演示 (MOCK)' : 'DeepSeek 实时 (REAL)',
    statusLabel: statusLabel(detail.status),
    createdAt: formatTime(detail.createdAt),
    durationText: formatDuration(detail.durationMs),
    riskReason: detail.riskReason || '未说明',
    summary: detail.summary || '暂无摘要',
    chiefComplaint: fieldText(st.chiefComplaint),
    symptomsText: listFieldText(st.symptoms),
    pastHistoryText: listFieldText(st.pastHistory),
    structuredAllergy: fieldText(st.allergyHistory),
    indicators: Array.isArray(st.abnormalIndicators)
      ? st.abnormalIndicators.map((it) => ({
          name: it?.name || '-',
          value: it?.value || '-',
          interpretation: it?.interpretation || '-'
        }))
      : [],
    diagnoses: Array.isArray(detail.diagnoses)
      ? detail.diagnoses.map((d) => ({
          name: d?.name || '-',
          confidence:
            d?.confidence === 'HIGH' ? '高' : d?.confidence === 'MEDIUM' ? '中' : d?.confidence === 'LOW' ? '低' : '-',
          basis: d?.basis || '-'
        }))
      : [],
    furtherExamsText: stringArrText(sug.furtherExams),
    medicationNotesText: stringArrText(sug.medicationNotes),
    followUpText: stringArrText(sug.followUp),
    qcIssues: (issues || []).map((q) => ({
      title: q.title || '-',
      description: q.description || '',
      severityLabel: q.severity === 'HIGH' ? '严重' : q.severity === 'MEDIUM' ? '中度' : '提醒',
      sourceLabel: q.issueSource === 'RULE' ? '规则引擎' : 'AI 语义',
      handleLabel: handleLabel(q.handleStatus),
      handleNote: q.handleNote || ''
    })),
    hasReview: Boolean(detail.doctorComment || detail.reviewedAt || detail.revisedStructured),
    reviewedByName: detail.reviewedByName || '当前医生',
    reviewedAt: formatTime(detail.reviewedAt),
    doctorComment: detail.doctorComment || '',
    revised
  }
}
</script>

<style scoped>
.report-history-root {
  width: 100%;
}

.filter-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 18px 20px 2px;
  margin-bottom: 16px;
}

.filter-form .el-form-item {
  margin-bottom: 16px;
}

.table-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 16px 20px 20px;
}

.table-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.table-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}

.table-tip {
  font-size: 12px;
  color: #8c9bad;
}

.mock-source-tag {
  color: #722ed1;
  background-color: #f9f0ff;
  border-color: #d3adf7;
}

.score-text {
  font-weight: 700;
  font-size: 14px;
}

.score-good-text {
  color: #389e0d;
}

.score-warn-text {
  color: #d46b08;
}

.score-bad-text {
  color: #cf1322;
}

.op-btns {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: nowrap;
}

.op-btns .el-button + .el-button {
  margin-left: 8px;
}

.bold-link {
  font-weight: 600;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>

<!-- 打印样式必须为非 scoped 全局样式才能覆盖布局容器，仅针对本页类名作用域生效 -->
<style>
.print-report-area {
  display: none;
}

@media print {
  html,
  body,
  #app,
  .layout-container,
  .layout-body-container,
  .el-main,
  .main-content {
    height: auto !important;
    max-height: none !important;
    overflow: visible !important;
    margin: 0 !important;
    padding: 0 !important;
    width: 100% !important;
    background: #ffffff !important;
    color: #000000 !important;
  }

  /* 已进入专项报告打印态：隐藏屏幕台账只打印规范报告单 */
  .report-history-root.is-print-ready .report-history-screen {
    display: none !important;
  }

  .report-history-root.is-print-ready .print-report-area {
    display: block !important;
    position: static !important;
    width: 100% !important;
    color: #000000 !important;
    font-family: 'SimSun', 'Songti SC', 'PingFang SC', 'Microsoft YaHei', serif;
    font-size: 12px;
    line-height: 1.65;
    -webkit-print-color-adjust: exact;
    print-color-adjust: exact;
  }

  .print-report-area .print-header {
    text-align: center;
    border-bottom: 2px solid #000;
    padding-bottom: 10px;
    margin-bottom: 14px;
  }

  .print-report-area .print-header h1 {
    font-size: 22px;
    margin: 0 0 6px;
    letter-spacing: 2px;
  }

  .print-report-area .print-sub {
    font-size: 12px;
    color: #333;
  }

  .print-report-area .print-table {
    width: 100%;
    border-collapse: collapse;
    margin-bottom: 10px;
    font-size: 12px;
  }

  .print-report-area .print-table th,
  .print-report-area .print-table td {
    border: 1px solid #444;
    padding: 5px 8px;
    text-align: left;
    vertical-align: top;
    word-break: break-word;
  }

  .print-report-area .print-table th {
    background: #f2f2f2;
    font-weight: 600;
  }

  .print-report-area .meta-table th {
    width: 105px;
  }

  .print-report-area .print-section {
    margin-bottom: 12px;
  }

  .print-report-area h3 {
    font-size: 14px;
    margin: 10px 0 6px;
    border-left: 4px solid #333;
    padding-left: 8px;
    break-after: avoid;
  }

  .print-report-area h4 {
    font-size: 12.5px;
    margin: 8px 0 4px;
  }

  .print-report-area p {
    margin: 4px 0;
  }

  .print-report-area .print-list {
    margin: 4px 0 4px 20px;
    padding: 0;
  }

  .print-report-area .print-list li {
    margin-bottom: 3px;
  }

  .print-report-area tr,
  .print-report-area li {
    break-inside: avoid;
  }

  .print-report-area .print-note {
    font-size: 11px;
    color: #444;
  }

  .print-report-area .print-footer {
    margin-top: 20px;
    padding-top: 8px;
    border-top: 1px solid #000;
    font-size: 11.5px;
    text-align: center;
    font-weight: 600;
  }
}
</style>
