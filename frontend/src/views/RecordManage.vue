<template>
  <div class="record-manage-page">
    <!-- 顶部筛选卡片 -->
    <div class="page-card">
      <div class="filter-bar">
        <div class="filter-left">
          <el-input
            v-model="query.keyword"
            placeholder="病历编号 / 标题 / 患者姓名"
            clearable
            style="width: 220px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
          <el-select
            v-model="query.department"
            placeholder="全部科室"
            clearable
            filterable
            allow-create
            style="width: 155px"
          >
            <el-option v-for="dept in departmentOptions" :key="dept" :label="dept" :value="dept" />
          </el-select>
          <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 135px">
            <el-option label="待分析 (DRAFT)" value="DRAFT" />
            <el-option label="分析中 (ANALYZING)" value="ANALYZING" />
            <el-option label="待复核 (PENDING_REVIEW)" value="PENDING_REVIEW" />
            <el-option label="已复核 (REVIEWED)" value="REVIEWED" />
            <el-option label="分析失败 (FAILED)" value="FAILED" />
          </el-select>
          <el-select v-model="query.riskLevel" placeholder="全部风险" clearable style="width: 130px">
            <el-option label="低危 (LOW)" value="LOW" />
            <el-option label="中危 (MEDIUM)" value="MEDIUM" />
            <el-option label="高危 (HIGH)" value="HIGH" />
          </el-select>
          <el-button type="primary" plain :loading="loading" @click="handleSearch">查询</el-button>
          <el-button :disabled="loading" @click="handleReset">重置</el-button>
        </div>
        <el-button type="primary" @click="router.push('/records/edit')">
          <el-icon style="margin-right: 4px"><Plus /></el-icon>新建病历
        </el-button>
      </div>

      <!-- 患者 ID 过滤提示（来自路由 ?patientId=xxx） -->
      <div v-if="patientIdFilter" class="patient-filter-banner">
        <el-tag type="primary" effect="light" closable @close="clearPatientFilter">
          已按指定患者筛选（患者ID：{{ patientIdFilter }}）
        </el-tag>
        <el-button link type="primary" size="small" @click="clearPatientFilter">清除筛选</el-button>
      </div>
    </div>

    <!-- 病历表格卡片 -->
    <div class="page-card">
      <el-table v-loading="loading" :data="tableData" border stripe style="width: 100%">
        <el-table-column prop="recordNo" label="病历编号" width="150" show-overflow-tooltip />
        <el-table-column prop="title" label="病历标题" min-width="190" show-overflow-tooltip />
        <el-table-column label="患者" width="135">
          <template #default="{ row }">
            <div class="patient-cell">
              <strong>{{ row.patientName || '-' }}</strong>
              <div class="sub-text">
                {{ genderLabel(row.patientGender) }} / {{ row.patientAge != null ? row.patientAge + '岁' : '-' }}
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="department" label="科室" width="115" show-overflow-tooltip />
        <el-table-column label="就诊类型" width="90" align="center">
          <template #default="{ row }">{{ visitTypeLabel(row.visitType) }}</template>
        </el-table-column>
        <el-table-column prop="visitDate" label="就诊日期" width="110" align="center" />
        <el-table-column label="当前版本" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" type="primary">v{{ row.currentVersionNo || 1 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最新风险" width="90" align="center">
          <template #default="{ row }">
            <risk-tag :level="row.latestRiskLevel" />
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <status-tag :status="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="320" fixed="right">
          <template #default="{ row }">
            <div class="action-cell">
              <!-- DRAFT / FAILED：发起分析 -->
              <template v-if="row.status === 'DRAFT' || row.status === 'FAILED'">
                <el-button
                  type="primary"
                  size="small"
                  :loading="isRowAnalyzing(row.id)"
                  @click="handleAnalyze(row, false)"
                >
                  发起分析
                </el-button>
              </template>
              <!-- PENDING_REVIEW：查看分析 + 去复核 -->
              <template v-else-if="row.status === 'PENDING_REVIEW'">
                <el-button type="primary" size="small" @click="goAnalysisPage(row)">查看分析</el-button>
                <el-button type="warning" size="small" plain @click="goReview(row)">去复核</el-button>
              </template>
              <!-- REVIEWED：查看报告 -->
              <template v-else-if="row.status === 'REVIEWED'">
                <el-button type="primary" size="small" @click="goAnalysisPage(row)">查看报告</el-button>
              </template>
              <!-- ANALYZING：展示分析中状态 -->
              <template v-else-if="row.status === 'ANALYZING'">
                <el-button type="primary" size="small" loading disabled>分析中</el-button>
              </template>
              <template v-else>
                <el-button type="primary" size="small" @click="goAnalysisPage(row)">查看详情</el-button>
              </template>

              <el-button link type="primary" size="small" @click="router.push('/records/edit/' + row.id)">编辑</el-button>
              <el-button link type="primary" size="small" @click="openVersionDrawer(row)">历史版本</el-button>
              <el-button
                link
                type="danger"
                size="small"
                :loading="deletingId === row.id"
                @click="handleDelete(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无符合条件的病历记录" :image-size="90" />
        </template>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <!-- 历史版本抽屉 -->
    <el-drawer
      v-model="versionDrawerVisible"
      size="600px"
      :title="'历史版本 - ' + (versionRecord?.title || '')"
    >
      <div v-loading="versionLoading" class="version-drawer-body">
        <template v-if="versionList.length > 0">
          <el-timeline class="version-timeline">
            <el-timeline-item
              v-for="(item, index) in versionList"
              :key="item.id"
              :type="isCurrentVersion(item) ? 'primary' : ''"
              :hollow="!isCurrentVersion(item)"
            >
              <div
                class="version-card"
                :class="{ active: selectedVersion && selectedVersion.id === item.id }"
                @click="selectedVersion = item"
              >
                <div class="version-card-head">
                  <div>
                    <strong>v{{ item.versionNo }}</strong>
                    <el-tag
                      v-if="isCurrentVersion(item)"
                      type="success"
                      size="small"
                      effect="light"
                      style="margin-left: 8px"
                    >
                      当前版本
                    </el-tag>
                    <el-tag v-if="index === 0 && !isCurrentVersion(item)" size="small" type="info" effect="plain" style="margin-left: 8px">
                      最新创建
                    </el-tag>
                  </div>
                  <span class="version-source">{{ sourceLabel(item.sourceType) }}</span>
                </div>
                <div class="version-note">修订说明：{{ item.changeNote || '无' }}</div>
                <div class="version-time">
                  {{ fmtTime(item.createdAt) }}
                  <span v-if="item.fileName"> · {{ item.fileName }}</span>
                </div>
              </div>
            </el-timeline-item>
          </el-timeline>

          <div v-if="selectedVersion" class="version-preview-panel">
            <div class="preview-head">
              <span>v{{ selectedVersion.versionNo }} 原文预览（{{ (selectedVersion.rawContent || '').length }} 字）</span>
              <el-button
                v-if="selectedVersion.reportId"
                type="primary"
                link
                size="small"
                @click="goVersionReport(selectedVersion)"
              >
                查看该版报告 →
              </el-button>
            </div>
            <pre class="raw-preview">{{ selectedVersion.rawContent || '' }}</pre>
          </div>
        </template>
        <el-empty v-else-if="!versionLoading" description="暂无历史版本记录" :image-size="90" />
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'
import { deleteRecord, listRecordVersions, pageRecords, triggerAnalysis } from '../api/record'

const route = useRoute()
const router = useRouter()

const departmentOptions = ['心血管内科', '呼吸内科', '消化内科', '神经内科', '全科']

const loading = ref(false)
const tableData = ref([])
const total = ref(0)
const deletingId = ref(null)
const analyzingMap = reactive({})

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  department: '',
  status: '',
  riskLevel: ''
})
const patientIdFilter = ref(null)

// 历史版本抽屉状态
const versionDrawerVisible = ref(false)
const versionLoading = ref(false)
const versionRecord = ref(null)
const versionList = ref([])
const selectedVersion = ref(null)

function genderLabel(gender) {
  if (gender === 'MALE') return '男'
  if (gender === 'FEMALE') return '女'
  return '未知'
}

function visitTypeLabel(type) {
  if (type === 'INPATIENT') return '住院'
  if (type === 'EMERGENCY') return '急诊'
  return '门诊'
}

function sourceLabel(source) {
  return source === 'FILE_UPLOAD' ? '文件解析' : '手动录入'
}

function fmtTime(value) {
  return value ? String(value).replace('T', ' ') : '-'
}

function isCurrentVersion(item) {
  if (!versionRecord.value) return false
  if (versionRecord.value.currentVersionId && item.versionId) {
    return item.versionId === versionRecord.value.currentVersionId || item.id === versionRecord.value.currentVersionId
  }
  return item.versionNo === versionRecord.value.currentVersionNo
}

function isRowAnalyzing(id) {
  return !!analyzingMap[id]
}

/** 加载病历列表 */
async function loadRecords() {
  loading.value = true
  try {
    const params = {
      pageNum: query.pageNum,
      pageSize: query.pageSize
    }
    if (query.keyword && query.keyword.trim()) params.keyword = query.keyword.trim()
    if (query.department) params.department = query.department
    if (query.status) params.status = query.status
    if (query.riskLevel) params.riskLevel = query.riskLevel
    if (patientIdFilter.value) params.patientId = patientIdFilter.value

    const data = await pageRecords(params)
    tableData.value = (data && data.list) || []
    total.value = (data && data.total) || 0
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载病历列表失败')
    }
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadRecords()
}

function handleReset() {
  query.keyword = ''
  query.department = ''
  query.status = ''
  query.riskLevel = ''
  query.pageNum = 1
  if (route.query.patientId) {
    clearPatientFilter()
  } else {
    loadRecords()
  }
}

function handlePageChange(page) {
  query.pageNum = page
  loadRecords()
}

function handleSizeChange(size) {
  query.pageSize = size
  query.pageNum = 1
  loadRecords()
}

function clearPatientFilter() {
  const newQuery = { ...route.query }
  delete newQuery.patientId
  router.replace({ path: route.path, query: newQuery })
  // 若原本路由就没有 patientId，watch 不会触发，需主动刷新
  if (!route.query.patientId) {
    patientIdFilter.value = null
    query.pageNum = 1
    loadRecords()
  }
}

/** 监听路由 patientId 变化，支持外部看板/患者页跳转自动过滤 */
watch(
  () => route.query.patientId,
  (val) => {
    patientIdFilter.value = val ? Number(val) : null
    query.pageNum = 1
    loadRecords()
  },
  { immediate: true }
)

/**
 * 发起智能分析（支持 409 重复分析二次确认后带 confirmed=true 重试）。
 */
async function handleAnalyze(row, confirmed) {
  if (!row.currentVersionId) {
    ElMessage.warning('当前病历缺少版本信息，请重新编辑保存后再发起分析')
    return
  }
  analyzingMap[row.id] = true
  try {
    const res = await triggerAnalysis(row.currentVersionId, confirmed)
    ElMessage.success('智能分析完成')
    if (res && res.reportId) {
      router.push('/records/' + row.id + '/analysis?reportId=' + res.reportId)
    } else {
      router.push('/records/' + row.id + '/analysis')
    }
  } catch (err) {
    if (!confirmed && err.code === 409) {
      // 先释放 loading，让用户确认期间界面可交互（确认重试时重新置 loading）
      delete analyzingMap[row.id]
      try {
        await ElMessageBox.confirm(err.message || '该版本已存在分析报告，是否确认重新分析？', '重复分析确认', {
          confirmButtonText: '确认重新分析',
          cancelButtonText: '取消',
          type: 'warning'
        })
      } catch {
        return
      }
      await handleAnalyze(row, true)
      return
    }
    if (err.code !== 401) {
      ElMessage.error(err.message || '发起分析失败，请稍后重试')
    }
    // 刷新列表同步最新病历状态（例如分析失败后变为 FAILED）
    loadRecords()
  } finally {
    delete analyzingMap[row.id]
  }
}

function goAnalysisPage(row) {
  if (row.latestReportId) {
    router.push(`/records/${row.id}/analysis?reportId=${row.latestReportId}`)
  } else {
    router.push(`/records/${row.id}/analysis`)
  }
}

function goReview(row) {
  if (row.latestReportId) {
    router.push(`/reports/${row.latestReportId}/review`)
  } else {
    ElMessage.warning('该病历暂无有效分析报告，请先查看分析或重新发起分析')
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(
      `确定要删除病历「${row.title}（${row.recordNo}）」吗？`,
      '删除病历确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }

  deletingId.value = row.id
  try {
    await deleteRecord(row.id)
    ElMessage.success('删除成功')
    if (tableData.value.length === 1 && query.pageNum > 1) {
      query.pageNum -= 1
    }
    loadRecords()
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '删除病历失败')
    }
  } finally {
    deletingId.value = null
  }
}

async function openVersionDrawer(row) {
  versionRecord.value = row
  versionDrawerVisible.value = true
  versionLoading.value = true
  versionList.value = []
  selectedVersion.value = null
  try {
    const list = await listRecordVersions(row.id)
    versionList.value = list || []
    const current = versionList.value.find((v) => isCurrentVersion(v)) || versionList.value[0] || null
    selectedVersion.value = current
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载历史版本失败')
    }
  } finally {
    versionLoading.value = false
  }
}

function goVersionReport(item) {
  if (!versionRecord.value || !item.reportId) return
  router.push(`/records/${versionRecord.value.id}/analysis?reportId=${item.reportId}`)
}
</script>

<style scoped>
.filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.filter-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.patient-filter-banner {
  margin-top: 12px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.sub-text {
  font-size: 12px;
  color: #8c9bad;
  margin-top: 2px;
}

.action-cell {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
}

.action-cell :deep(.el-button + .el-button) {
  margin-left: 0;
}

.action-cell :deep(.el-button.is-link) {
  padding: 4px 2px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.version-drawer-body {
  min-height: 300px;
}

.version-card {
  border: 1px solid #e8ecf2;
  border-radius: 8px;
  padding: 10px 12px;
  cursor: pointer;
  transition: all 0.2s ease;
  background: #ffffff;
}

.version-card:hover {
  border-color: #91caff;
}

.version-card.active {
  border-color: #1677ff;
  background: #f0f7ff;
  box-shadow: 0 0 0 1px rgba(22, 119, 255, 0.15);
}

.version-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.version-source {
  font-size: 12px;
  color: #5c6b7f;
}

.version-note {
  font-size: 12px;
  color: #455366;
  margin: 6px 0 4px;
}

.version-time {
  font-size: 12px;
  color: #8c9bad;
}

.version-preview-panel {
  margin-top: 8px;
  border-top: 1px dashed #d9e2ec;
  padding-top: 12px;
}

.preview-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  color: #1f2d3d;
  margin-bottom: 8px;
}

.raw-preview {
  background: #f8fafc;
  border: 1px solid #e8ecf2;
  border-radius: 8px;
  padding: 12px;
  margin: 0;
  max-height: 360px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: 'Consolas', 'Courier New', monospace;
  font-size: 12.5px;
  line-height: 1.65;
  color: #1f2d3d;
}
</style>
