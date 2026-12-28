<template>
  <div class="log-manage-page">
    <!-- 筛选栏卡片 -->
    <div class="page-card">
      <div class="page-header-bar">
        <div>
          <h3 class="page-title">操作与异常日志审计</h3>
          <p class="page-desc">基于 Spring AOP 全链路采集操作行为、耗时与异常摘要（仅管理员可见）</p>
        </div>
        <div class="header-actions">
          <span class="export-hint">最多导出 5000 条</span>
          <el-button
            type="primary"
            :loading="exporting"
            @click="handleExport"
          >
            <el-icon><Download /></el-icon>
            <span>导出 Excel</span>
          </el-button>
          <el-button @click="loadLogs">
            <el-icon><Refresh /></el-icon>
            <span>刷新</span>
          </el-button>
        </div>
      </div>

      <el-form :inline="true" :model="query" class="filter-form" @submit.prevent>
        <el-form-item label="操作人">
          <el-input
            v-model="query.username"
            placeholder="操作人账号"
            clearable
            style="width: 150px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item label="模块">
          <el-select
            v-model="query.module"
            placeholder="全部模块"
            clearable
            filterable
            allow-create
            style="width: 170px"
            @change="handleSearch"
          >
            <el-option
              v-for="m in moduleOptions"
              :key="m"
              :label="m"
              :value="m"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select
            v-model="query.status"
            placeholder="全部状态"
            clearable
            style="width: 130px"
            @change="handleSearch"
          >
            <el-option label="SUCCESS（成功）" value="SUCCESS" />
            <el-option label="FAIL（失败）" value="FAIL" />
          </el-select>
        </el-form-item>
        <el-form-item label="时间范围">
          <el-date-picker
            v-model="timeRange"
            type="datetimerange"
            range-separator="至"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 日志列表与分页 -->
    <div class="page-card">
      <el-table v-loading="loading" :data="logList" border stripe style="width: 100%">
        <el-table-column label="RequestId" min-width="215">
          <template #default="{ row }">
            <div class="request-id-cell">
              <el-tag size="small" type="info" effect="plain" class="mono-tag">
                {{ row.requestId }}
              </el-tag>
              <el-button
                link
                type="primary"
                size="small"
                class="copy-btn"
                @click="copyText(row.requestId)"
              >
                复制
              </el-button>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="username" label="操作人" width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.username || '-' }}</template>
        </el-table-column>
        <el-table-column prop="module" label="模块" width="110" show-overflow-tooltip />
        <el-table-column prop="action" label="操作" min-width="135" show-overflow-tooltip />
        <el-table-column label="请求方法与路径" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="method-badge">{{ row.httpMethod }}</span>
            <span class="mono-text">{{ row.requestUri }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 'SUCCESS' ? 'success' : 'danger'" effect="light">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="100" align="right">
          <template #default="{ row }">{{ row.costMs ?? 0 }} ms</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="记录时间" width="168" show-overflow-tooltip>
          <template #default="{ row }">{{ row.createdAt || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="86" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </div>

    <!-- 日志详情弹窗 -->
    <el-dialog v-model="detailVisible" title="日志审计详情" width="760px">
      <el-descriptions v-if="currentLog" :column="2" border>
        <el-descriptions-item label="日志 ID">{{ currentLog.id }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ currentLog.username || '-' }}</el-descriptions-item>
        <el-descriptions-item label="RequestId" :span="2">
          <div class="request-id-cell">
            <span class="mono-text">{{ currentLog.requestId }}</span>
            <el-button link type="primary" size="small" @click="copyText(currentLog.requestId)">
              复制
            </el-button>
          </div>
        </el-descriptions-item>
        <el-descriptions-item label="功能模块">{{ currentLog.module }}</el-descriptions-item>
        <el-descriptions-item label="操作描述">{{ currentLog.action }}</el-descriptions-item>
        <el-descriptions-item label="请求方法与 URI" :span="2">
          <span class="method-badge">{{ currentLog.httpMethod }}</span>
          <span class="mono-text">{{ currentLog.requestUri }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="客户端 IP">{{ currentLog.requestIp || '-' }}</el-descriptions-item>
        <el-descriptions-item label="执行状态">
          <el-tag :type="currentLog.status === 'SUCCESS' ? 'success' : 'danger'" size="small">
            {{ currentLog.status }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="接口耗时">{{ currentLog.costMs ?? 0 }} ms</el-descriptions-item>
        <el-descriptions-item label="记录时间">{{ currentLog.createdAt }}</el-descriptions-item>
        <el-descriptions-item label="异常 / 失败详情" :span="2">
          <pre
            class="error-msg-pre"
            :class="{ 'has-error': !!currentLog.errorMsg }"
          >{{ currentLog.errorMsg || '无（本次操作执行成功）' }}</pre>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button type="primary" @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Download, Refresh } from '@element-plus/icons-vue'
import { pageLogs } from '../api/log'
import { downloadExcel } from '../utils/download'

const route = useRoute()

const moduleOptions = [
  '认证管理',
  '用户管理',
  '患者管理',
  '病历管理',
  '病历分析',
  '病历复核',
  'Prompt管理',
  '后台管理',
  '数据回收站',
  '日志管理'
]

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  username: '',
  module: '',
  status: ''
})
const timeRange = ref(null)

const logList = ref([])
const total = ref(0)
const loading = ref(false)
const exporting = ref(false)

const detailVisible = ref(false)
const currentLog = ref(null)

/** 构造通用筛选参数（列表查询与 Excel 导出复用同一口径） */
function buildFilterParams() {
  const params = {}
  if (query.username && query.username.trim()) {
    params.username = query.username.trim()
  }
  if (query.module && query.module.trim()) {
    params.module = query.module.trim()
  }
  if (query.status) {
    params.status = query.status
  }
  if (Array.isArray(timeRange.value) && timeRange.value.length === 2) {
    params.startTime = timeRange.value[0]
    params.endTime = timeRange.value[1]
  }
  return params
}

/** 加载日志分页列表 */
async function loadLogs() {
  loading.value = true
  try {
    const params = {
      ...buildFilterParams(),
      pageNum: query.pageNum,
      pageSize: query.pageSize
    }

    const data = await pageLogs(params)
    logList.value = data?.list || []
    total.value = Number(data?.total || 0)
    query.pageNum = Number(data?.pageNum || query.pageNum)
    query.pageSize = Number(data?.pageSize || query.pageSize)
  } catch (e) {
    // 全局拦截器已统一提示
  } finally {
    loading.value = false
  }
}

/** 按当前筛选条件导出 Excel（最多最新 5000 条） */
async function handleExport() {
  if (exporting.value) {
    return
  }
  exporting.value = true
  try {
    const params = buildFilterParams()
    await downloadExcel('/admin/logs/export', params, 'operation-logs.xlsx')
    if (total.value > 5000) {
      ElMessage.warning(`当前筛选共 ${total.value} 条，已导出最新 5000 条`)
    } else {
      ElMessage.success('导出成功')
    }
  } catch (e) {
    // downloadExcel 已统一提示错误与处理 401
  } finally {
    exporting.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadLogs()
}

function handleReset() {
  query.username = ''
  query.module = ''
  query.status = ''
  timeRange.value = null
  query.pageNum = 1
  query.pageSize = 10
  loadLogs()
}

function handleSizeChange() {
  query.pageNum = 1
  loadLogs()
}

function handleCurrentChange() {
  loadLogs()
}

function openDetail(row) {
  currentLog.value = row
  detailVisible.value = true
}

/** 复制文本到剪贴板（兼容非 HTTPS 环境降级方案） */
async function copyText(text) {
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
    ElMessage.warning('复制失败，请手动选中复制')
  }
}

onMounted(() => {
  const qStatus = typeof route.query.status === 'string' ? route.query.status.trim() : ''
  if (qStatus === 'SUCCESS' || qStatus === 'FAIL') {
    query.status = qStatus
  }
  const qModule = typeof route.query.module === 'string' ? route.query.module.trim() : ''
  if (qModule) {
    query.module = qModule
  }
  const qUsername = typeof route.query.username === 'string' ? route.query.username.trim() : ''
  if (qUsername) {
    query.username = qUsername
  }
  loadLogs()
})
</script>

<style scoped>
.page-desc {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--text-muted);
}

.header-actions {
  display: inline-flex;
  align-items: center;
  gap: 10px;
}

.export-hint {
  font-size: 12px;
  color: var(--text-muted);
}

.filter-form {
  margin-top: 8px;
  margin-bottom: -18px;
}

.request-id-cell {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.mono-tag {
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
}

.mono-text {
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
  color: #334155;
}

.method-badge {
  display: inline-block;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
  font-weight: 600;
  color: #1677ff;
  background: #e6f4ff;
  border-radius: 4px;
  padding: 1px 6px;
  margin-right: 6px;
}

.copy-btn {
  padding: 0 4px;
}

.error-msg-pre {
  margin: 0;
  padding: 8px 10px;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  color: #5c6b7f;
  background: #f8fafc;
  border-radius: 6px;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 220px;
  overflow-y: auto;
}

.error-msg-pre.has-error {
  color: #cf1322;
  background: #fff1f0;
  border: 1px solid #ffa39e;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
