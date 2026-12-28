<template>
  <div class="recycle-bin-page">
    <!-- 顶部合规说明与数量汇总卡片 -->
    <div class="page-card header-card">
      <div class="page-header-bar">
        <div>
          <h3 class="page-title">数据回收站</h3>
          <p class="page-desc">
            统一管理已逻辑删除的病历与患者档案，支持安全校验恢复与关联冲突确认
          </p>
        </div>

        <div class="summary-badges">
          <div class="summary-chip">
            <span class="chip-label">已删除病历</span>
            <el-badge :value="recordTotal" :max="999" type="danger" class="inline-badge" />
          </div>
          <div class="summary-chip">
            <span class="chip-label">已删除患者</span>
            <el-badge :value="patientTotal" :max="999" type="warning" class="inline-badge" />
          </div>
        </div>
      </div>

      <el-alert
        type="info"
        show-icon
        :closable="false"
        title="医疗数据合规保留策略：为保护数据库外键完整性与临床操作审计链，回收站仅支持逻辑恢复，不支持物理硬删除。"
      />
    </div>

    <!-- 双 Tab 页签列表卡片 -->
    <div class="page-card">
      <el-tabs v-model="activeTab" class="recycle-tabs" @tab-change="handleTabChange">
        <!-- Tab 1：已删除病历 -->
        <el-tab-pane name="records">
          <template #label>
            <span class="tab-label">
              <span>已删除病历</span>
              <el-badge
                :value="recordTotal"
                :max="999"
                :hidden="recordTotal <= 0"
                type="danger"
                class="inline-badge"
              />
            </span>
          </template>

          <el-form :inline="true" :model="recordQuery" class="filter-form" @submit.prevent>
            <el-form-item label="关键字">
              <el-input
                v-model="recordQuery.keyword"
                placeholder="病历编号 / 标题 / 患者姓名"
                clearable
                style="width: 260px"
                @keyup.enter="handleRecordSearch"
                @clear="handleRecordSearch"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" class="btn-indigo" @click="handleRecordSearch">
                查询
              </el-button>
              <el-button @click="handleRecordReset">重置</el-button>
              <el-button :loading="recordLoading" @click="refreshAll">
                <el-icon><Refresh /></el-icon>
                <span>刷新</span>
              </el-button>
            </el-form-item>
          </el-form>

          <el-table
            v-loading="recordLoading"
            :data="recordList"
            border
            stripe
            style="width: 100%"
            empty-text="回收站暂无已删除病历"
          >
            <el-table-column prop="recordNo" label="病历编号" min-width="148" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.recordNo || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="title" label="病历标题" min-width="200" show-overflow-tooltip />
            <el-table-column label="所属患者" min-width="168" show-overflow-tooltip>
              <template #default="{ row }">
                <div class="patient-cell">
                  <span>{{ row.patientName || (row.patientId != null ? `ID: ${row.patientId}` : '-') }}</span>
                  <el-tag
                    v-if="row.patientDeleted"
                    type="danger"
                    size="small"
                    effect="light"
                  >
                    患者已删除
                  </el-tag>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="department" label="科室" min-width="115" show-overflow-tooltip>
              <template #default="{ row }">{{ row.department || '-' }}</template>
            </el-table-column>
            <el-table-column label="主管医生" min-width="110" show-overflow-tooltip>
              <template #default="{ row }">
                {{ row.doctorName || (row.doctorId != null ? `ID: ${row.doctorId}` : '-') }}
              </template>
            </el-table-column>
            <el-table-column label="原状态" width="108" align="center">
              <template #default="{ row }">
                <StatusTag :status="row.status" />
              </template>
            </el-table-column>
            <el-table-column prop="deletedAt" label="删除时间" width="168" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.deletedAt || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120" align="center" fixed="right">
              <template #default="{ row }">
                <el-button
                  type="primary"
                  size="small"
                  link
                  class="link-indigo"
                  :loading="restoringRecordId === row.id"
                  :disabled="isAnyRestoring && restoringRecordId !== row.id"
                  @click="handleRestoreRecord(row)"
                >
                  恢复病历
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="recordQuery.pageNum"
              v-model:page-size="recordQuery.pageSize"
              :total="recordTotal"
              :page-sizes="[10, 20, 50]"
              layout="total, sizes, prev, pager, next, jumper"
              background
              @size-change="handleRecordSizeChange"
              @current-change="loadDeletedRecords"
            />
          </div>
        </el-tab-pane>

        <!-- Tab 2：已删除患者 -->
        <el-tab-pane name="patients">
          <template #label>
            <span class="tab-label">
              <span>已删除患者</span>
              <el-badge
                :value="patientTotal"
                :max="999"
                :hidden="patientTotal <= 0"
                type="warning"
                class="inline-badge"
              />
            </span>
          </template>

          <el-form :inline="true" :model="patientQuery" class="filter-form" @submit.prevent>
            <el-form-item label="关键字">
              <el-input
                v-model="patientQuery.keyword"
                placeholder="患者编号 / 姓名 / 手机号"
                clearable
                style="width: 260px"
                @keyup.enter="handlePatientSearch"
                @clear="handlePatientSearch"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" class="btn-indigo" @click="handlePatientSearch">
                查询
              </el-button>
              <el-button @click="handlePatientReset">重置</el-button>
              <el-button :loading="patientLoading" @click="refreshAll">
                <el-icon><Refresh /></el-icon>
                <span>刷新</span>
              </el-button>
            </el-form-item>
          </el-form>

          <el-table
            v-loading="patientLoading"
            :data="patientList"
            border
            stripe
            style="width: 100%"
            empty-text="回收站暂无已删除患者"
          >
            <el-table-column prop="patientNo" label="患者编号" min-width="148" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.patientNo || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="姓名" min-width="110" show-overflow-tooltip />
            <el-table-column label="性别 / 年龄" width="110" align="center">
              <template #default="{ row }">{{ formatGenderAge(row) }}</template>
            </el-table-column>
            <el-table-column prop="phone" label="脱敏手机号" min-width="130" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.phone || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="当前归属医生" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">
                {{ row.creatorName || (row.creatorId != null ? `ID: ${row.creatorId}` : '-') }}
              </template>
            </el-table-column>
            <el-table-column label="名下已删病历数" width="132" align="center">
              <template #default="{ row }">
                <el-tag
                  v-if="Number(row.deletedRecordCount || 0) > 0"
                  type="warning"
                  size="small"
                  effect="light"
                >
                  {{ row.deletedRecordCount }} 份
                </el-tag>
                <span v-else class="text-muted">0</span>
              </template>
            </el-table-column>
            <el-table-column prop="deletedAt" label="删除时间" width="168" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="mono-text">{{ row.deletedAt || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120" align="center" fixed="right">
              <template #default="{ row }">
                <el-button
                  type="primary"
                  size="small"
                  link
                  class="link-indigo"
                  :loading="restoringPatientId === row.id"
                  :disabled="isAnyRestoring && restoringPatientId !== row.id"
                  @click="handleRestorePatient(row)"
                >
                  恢复患者
                </el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="pagination-bar">
            <el-pagination
              v-model:current-page="patientQuery.pageNum"
              v-model:page-size="patientQuery.pageSize"
              :total="patientTotal"
              :page-sizes="[10, 20, 50]"
              layout="total, sizes, prev, pager, next, jumper"
              background
              @size-change="handlePatientSizeChange"
              @current-change="loadDeletedPatients"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- F04：原归属账号已变更为管理员时，恢复前指定接管启用医生弹窗 -->
    <el-dialog
      v-model="assignDialogVisible"
      title="指定接管医生并恢复"
      width="500px"
      :close-on-click-modal="false"
      @closed="handleAssignDialogClosed"
    >
      <div v-loading="assignLoading">
        <el-alert
          type="warning"
          show-icon
          :closable="false"
          style="margin-bottom: 14px"
          :title="assignHintText"
        />
        <el-form label-width="92px">
          <el-form-item label="接管医生" required>
            <el-select
              v-model="assignSelectedDoctorId"
              placeholder="请选择一名启用状态的医生"
              filterable
              clearable
              style="width: 100%"
            >
              <el-option
                v-for="doc in assignCandidateDoctors"
                :key="doc.id"
                :label="formatCandidateLabel(doc)"
                :value="doc.id"
              />
            </el-select>
            <div v-if="!assignLoading && assignCandidateDoctors.length === 0" class="assign-empty-hint">
              当前暂无启用状态的医生可供接管，请先在用户管理中启用或新建医生账号
            </div>
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="assignDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          class="btn-indigo"
          :loading="assignSubmitting"
          :disabled="!assignSelectedDoctorId || assignLoading"
          @click="confirmAssignRestore"
        >
          确认接管并恢复
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import {
  pageDeletedPatients,
  pageDeletedRecords,
  restoreDeletedPatient,
  restoreDeletedRecord
} from '../api/admin'
import { pageUsers } from '../api/user'
import { loadActiveDoctorCandidates } from '../utils/doctorCandidates'
import StatusTag from '../components/StatusTag.vue'

const router = useRouter()
const activeTab = ref('records')

const recordQuery = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: ''
})
const patientQuery = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: ''
})

const recordList = ref([])
const recordTotal = ref(0)
const recordLoading = ref(false)

const patientList = ref([])
const patientTotal = ref(0)
const patientLoading = ref(false)

// 恢复动作防连点锁定
const restoringRecordId = ref(null)
const restoringPatientId = ref(null)
const isAnyRestoring = computed(
  () => restoringRecordId.value !== null || restoringPatientId.value !== null
)

// F04：原归属账号角色已变更（非医生）时的接管医生选择弹窗状态
const assignDialogVisible = ref(false)
const assignLoading = ref(false)
const assignSubmitting = ref(false)
const assignHintText = ref('')
const assignCandidateDoctors = ref([])
const assignSelectedDoctorId = ref(undefined)
const assignContext = ref(null)

function formatCandidateLabel(doc) {
  const name = doc.realName || doc.username
  const dept = doc.department || '未填写科室'
  return `${name}（${doc.username} · ${dept}）`
}

function handleAssignDialogClosed() {
  assignContext.value = null
  assignHintText.value = ''
  assignSelectedDoctorId.value = undefined
  assignCandidateDoctors.value = []
}

async function openAssignDoctorDialog(context, hint) {
  assignContext.value = context
  assignHintText.value =
    hint || '原归属账号已变更为非医生角色，请选择一名启用医生接管后完成恢复。'
  assignSelectedDoctorId.value = undefined
  assignDialogVisible.value = true
  assignLoading.value = true
  try {
    assignCandidateDoctors.value = await loadActiveDoctorCandidates(pageUsers)
  } catch (e) {
    assignCandidateDoctors.value = []
  } finally {
    assignLoading.value = false
  }
}

async function confirmAssignRestore() {
  if (!assignContext.value || !assignSelectedDoctorId.value || assignSubmitting.value) {
    return
  }
  const doctorId = assignSelectedDoctorId.value
  const ctx = { ...assignContext.value }
  assignSubmitting.value = true
  try {
    if (ctx.type === 'patient') {
      await restoreDeletedPatient(ctx.row.id, { targetDoctorId: doctorId })
      assignDialogVisible.value = false
      await refreshAll()
      ElMessage.success('患者已恢复并转交至接管医生')
    } else if (ctx.type === 'record') {
      const res = await restoreDeletedRecord(ctx.row.id, {
        restorePatient: Boolean(ctx.opts?.restorePatient),
        confirmedDoctorId: doctorId
      })
      assignDialogVisible.value = false
      await refreshAll()
      ElMessage.success(res?.patientRestored ? '已联带恢复患者与病历并转交接管医生' : '病历已恢复并转交接管医生')
    }
  } catch (err) {
    if (err?.code === 401) {
      return
    }
    ElMessage.error(err?.message || '指定接管医生恢复失败，请刷新后重试')
    await refreshAll()
  } finally {
    assignSubmitting.value = false
  }
}

onMounted(() => {
  refreshAll()
})

/** 并发刷新病历与患者双列表，确保两枚数量徽标与关联状态始终准确 */
async function refreshAll() {
  await Promise.all([loadDeletedRecords(), loadDeletedPatients()])
}

function handleTabChange(name) {
  if (name === 'records') {
    loadDeletedRecords()
  } else {
    loadDeletedPatients()
  }
}

async function loadDeletedRecords() {
  recordLoading.value = true
  try {
    const params = {
      pageNum: recordQuery.pageNum,
      pageSize: recordQuery.pageSize
    }
    const kw = recordQuery.keyword.trim()
    if (kw) {
      params.keyword = kw
    }
    const data = await pageDeletedRecords(params)
    const list = Array.isArray(data?.list) ? data.list : []
    const total = Number(data?.total || 0)

    // 恢复完当前页最后一条后自动回退一页，避免停留在空页
    if (!list.length && total > 0 && recordQuery.pageNum > 1) {
      recordQuery.pageNum = Math.max(1, recordQuery.pageNum - 1)
      await loadDeletedRecords()
      return
    }
    recordList.value = list
    recordTotal.value = total
  } catch (e) {
    // 统一拦截器已提示错误
  } finally {
    recordLoading.value = false
  }
}

async function loadDeletedPatients() {
  patientLoading.value = true
  try {
    const params = {
      pageNum: patientQuery.pageNum,
      pageSize: patientQuery.pageSize
    }
    const kw = patientQuery.keyword.trim()
    if (kw) {
      params.keyword = kw
    }
    const data = await pageDeletedPatients(params)
    const list = Array.isArray(data?.list) ? data.list : []
    const total = Number(data?.total || 0)

    if (!list.length && total > 0 && patientQuery.pageNum > 1) {
      patientQuery.pageNum = Math.max(1, patientQuery.pageNum - 1)
      await loadDeletedPatients()
      return
    }
    patientList.value = list
    patientTotal.value = total
  } catch (e) {
    // 统一拦截器已提示错误
  } finally {
    patientLoading.value = false
  }
}

function handleRecordSearch() {
  recordQuery.pageNum = 1
  loadDeletedRecords()
}

function handleRecordReset() {
  recordQuery.keyword = ''
  recordQuery.pageNum = 1
  recordQuery.pageSize = 10
  loadDeletedRecords()
}

function handleRecordSizeChange() {
  recordQuery.pageNum = 1
  loadDeletedRecords()
}

function handlePatientSearch() {
  patientQuery.pageNum = 1
  loadDeletedPatients()
}

function handlePatientReset() {
  patientQuery.keyword = ''
  patientQuery.pageNum = 1
  patientQuery.pageSize = 10
  loadDeletedPatients()
}

function handlePatientSizeChange() {
  patientQuery.pageNum = 1
  loadDeletedPatients()
}

function formatGenderAge(row) {
  const rawGender = String(row?.gender ?? '').trim().toUpperCase()
  let genderText = '-'
  if (rawGender === 'M' || rawGender === '1' || rawGender === 'MALE' || rawGender === '男') {
    genderText = '男'
  } else if (rawGender === 'F' || rawGender === '2' || rawGender === 'FEMALE' || rawGender === '女') {
    genderText = '女'
  } else if (row?.gender) {
    genderText = String(row.gender)
  }
  const ageText = row?.age != null && row?.age !== '' ? `${row.age} 岁` : '-'
  return `${genderText} / ${ageText}`
}

/** 通用确认框，取消时返回 false（不抛出 reject 干扰控制流） */
async function confirmAction(message, title, confirmButtonText = '确认', type = 'warning') {
  try {
    await ElMessageBox.confirm(message, title, {
      confirmButtonText,
      cancelButtonText: '取消',
      type,
      closeOnClickModal: false
    })
    return true
  } catch (e) {
    return false
  }
}

/** 通用告警弹窗，关闭后继续执行后续刷新逻辑 */
async function showAlert(title, message, type = 'warning') {
  try {
    await ElMessageBox.alert(message, title, {
      confirmButtonText: '我知道了',
      type,
      closeOnClickModal: false
    })
  } catch (e) {
    // 用户点击关闭按钮无需额外处理
  }
}

/** 恢复成功且归属医生已停用时，读取 warning 并提供一键跳转交接入口 */
async function notifyOwnerDisabled(res, fallbackMsg) {
  const msg = res?.warning || fallbackMsg
  const goTransfer = await confirmAction(
    msg,
    '恢复成功（归属医生已停用）',
    '前往用户交接',
    'warning'
  )
  if (goTransfer) {
    const query = res?.ownerId != null ? { transferUserId: String(res.ownerId) } : {}
    router.push({ path: '/admin/users', query })
  }
}

/** 恢复已删除患者（不级联恢复名下已删除病历） */
async function handleRestorePatient(row) {
  if (isAnyRestoring.value) {
    return
  }
  const label = row.name || row.patientNo || `ID ${row.id}`
  const confirmed = await confirmAction(
    `确定恢复患者「${label}」吗？本次操作仅恢复患者档案，不会级联恢复其名下已删除的病历。`,
    '确认恢复患者',
    '确认恢复',
    'warning'
  )
  if (!confirmed) {
    return
  }

  restoringPatientId.value = row.id
  try {
    const res = await restoreDeletedPatient(row.id)
    await refreshAll()
    if (res?.ownerDisabled) {
      await notifyOwnerDisabled(res, '患者已恢复，但其当前归属医生已停用，建议前往用户管理交接。')
    } else {
      ElMessage.success('患者已恢复')
    }
  } catch (err) {
    if (err?.code === 401) {
      return
    }
    if (err?.code === 409) {
      const conflictType = err?.data?.conflictType
      if (conflictType === 'ALREADY_RESTORED') {
        ElMessage.info(err.message || '该患者已被恢复，列表已刷新')
      } else if (conflictType === 'OWNER_ROLE_CHANGED') {
        await openAssignDoctorDialog({ type: 'patient', row }, err.message)
        return
      } else {
        ElMessage.error(err.message || '恢复患者冲突，列表已刷新')
      }
      await refreshAll()
      return
    }
    ElMessage.error(err?.message || '恢复患者失败')
  } finally {
    restoringPatientId.value = null
  }
}

/** 点击【恢复病历】入口，加锁后进入严格冲突状态机 */
async function handleRestoreRecord(row) {
  if (isAnyRestoring.value) {
    return
  }
  restoringRecordId.value = row.id
  try {
    await executeRecordRestore(row, { restorePatient: false, confirmedDoctorId: undefined }, false)
  } finally {
    restoringRecordId.value = null
  }
}

/**
 * 恢复已删除病历与 409 结构化冲突状态机（严格对齐 docs/16 §4.2.4）：
 * - 仅根据 err.data.conflictType 决策，绝不根据提示文案猜测重试；
 * - 用户取消或出现未知冲突时立即停止；
 * - 同时触发多项冲突时保留已确认选项（如 restorePatient: true）。
 */
async function executeRecordRestore(
  row,
  opts = { restorePatient: false, confirmedDoctorId: undefined },
  hasPromptedInit = false
) {
  if (!hasPromptedInit) {
    const label = row.title || row.recordNo || `ID ${row.id}`
    const confirmed = await confirmAction(
      `确定恢复病历「${label}」（${row.recordNo || row.id}）吗？`,
      '确认恢复病历',
      '确认恢复',
      'warning'
    )
    if (!confirmed) {
      return
    }
  }

  const params = {
    restorePatient: Boolean(opts.restorePatient)
  }
  if (opts.confirmedDoctorId != null) {
    params.confirmedDoctorId = opts.confirmedDoctorId
  }

  try {
    const res = await restoreDeletedRecord(row.id, params)
    await refreshAll()
    if (res?.ownerDisabled) {
      const fallback = res?.patientRestored
        ? '已联带恢复患者与病历，但归属医生已停用，建议前往用户管理完成数据交接。'
        : '病历已恢复，但归属医生已停用，建议前往用户管理完成数据交接。'
      await notifyOwnerDisabled(res, fallback)
    } else {
      ElMessage.success(res?.patientRestored ? '已联带恢复患者与病历' : '病历已恢复')
    }
  } catch (err) {
    if (err?.code === 401) {
      return
    }
    if (err?.code !== 409) {
      ElMessage.error(err?.message || '恢复病历失败')
      return
    }

    const conflict = err?.data && typeof err.data === 'object' ? err.data : {}
    const conflictType = conflict.conflictType

    switch (conflictType) {
      case 'ALREADY_RESTORED': {
        ElMessage.info(err.message || '该病历已被恢复，列表已刷新')
        await refreshAll()
        return
      }
      case 'ANALYSIS_UNRESOLVED': {
        await showAlert(
          '无法直接恢复（分析状态未结）',
          err.message ||
            '该病历仍遗留 ANALYZING（分析中）状态。需在维护窗口确认旧分析任务全部结束，并按维护流程处理为 FAILED 后再重新恢复。',
          'warning'
        )
        return
      }
      case 'PATIENT_DELETED': {
        // 防止服务端重复返回相同冲突导致无限循环
        if (opts.restorePatient === true) {
          ElMessage.error(err.message || '所属患者仍处于删除状态，请刷新后重试')
          await refreshAll()
          return
        }
        const agreed = await confirmAction(
          '所属患者已删除，是否在同一事务内联带恢复该患者与病历？若后续仍需确认归属变更，取消不会产生任何数据写入。',
          '所属患者已删除',
          '联带恢复',
          'warning'
        )
        if (!agreed) {
          return
        }
        return executeRecordRestore(row, { ...opts, restorePatient: true }, true)
      }
      case 'OWNER_MISMATCH': {
        if (conflict.currentOwnerId == null) {
          await showAlert(
            '归属信息异常',
            err.message || '未获取到患者当前归属医生信息，请刷新后处理。',
            'error'
          )
          await refreshAll()
          return
        }
        // 防止已确认同一目标医生仍重复返回造成死循环
        if (
          opts.confirmedDoctorId != null &&
          Number(opts.confirmedDoctorId) === Number(conflict.currentOwnerId)
        ) {
          ElMessage.error(err.message || '归属确认未生效，请刷新后重试')
          await refreshAll()
          return
        }
        const ownerDesc = conflict.currentOwnerName
          ? `${conflict.currentOwnerName}（ID: ${conflict.currentOwnerId}）`
          : `医生 ID: ${conflict.currentOwnerId}`
        const agreed = await confirmAction(
          `该病历原主管医生与患者当前归属医生不一致。确认后将把该病历转交至当前归属医生 ${ownerDesc} 并恢复（保留原版本作者与历史复核签名），是否继续？`,
          '确认转交归属并恢复',
          '确认转交并恢复',
          'warning'
        )
        if (!agreed) {
          return
        }
        // 保留已确认的 restorePatient 选项一并提交
        return executeRecordRestore(
          row,
          {
            restorePatient: Boolean(opts.restorePatient),
            confirmedDoctorId: conflict.currentOwnerId
          },
          true
        )
      }
      case 'OWNER_ROLE_CHANGED': {
        await openAssignDoctorDialog(
          { type: 'record', row, opts: { ...opts } },
          err.message
        )
        return
      }
      case 'OWNER_UNAVAILABLE':
      case 'STALE_OWNER': {
        await showAlert(
          conflictType === 'OWNER_UNAVAILABLE' ? '接收医生不可用' : '患者归属已变更',
          err.message ||
            '患者当前归属医生状态不可用或归属已发生变化，请刷新列表并先前往用户管理处理归属后再恢复。',
          'warning'
        )
        await refreshAll()
        return
      }
      default: {
        ElMessage.error(err.message || '恢复冲突，请刷新后重试')
        return
      }
    }
  }
}
</script>

<style scoped>
.recycle-bin-page {
  width: 100%;
}

.header-card {
  margin-bottom: 16px;
}

.page-desc {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--text-muted);
}

.summary-badges {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.summary-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  font-size: 13px;
}

.chip-label {
  color: #475569;
  font-weight: 500;
}

.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

/* 将 el-badge 设为行内静态显示，防止在 el-tabs 标签内被裁剪 */
:deep(.inline-badge) {
  display: inline-flex;
  align-items: center;
}

:deep(.inline-badge .el-badge__content) {
  position: static;
  transform: none;
}

.filter-form {
  margin-top: 6px;
  margin-bottom: -6px;
}

.patient-cell {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.mono-text {
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
  color: #334155;
}

.text-muted {
  color: #94a3b8;
}

.btn-indigo {
  --el-button-bg-color: var(--admin-accent, #4f46e5);
  --el-button-border-color: var(--admin-accent, #4f46e5);
  --el-button-hover-bg-color: #6366f1;
  --el-button-hover-border-color: #6366f1;
  --el-button-active-bg-color: #4338ca;
  --el-button-active-border-color: #4338ca;
}

.link-indigo {
  color: var(--admin-accent, #4f46e5);
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.assign-empty-hint {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 6px;
}
</style>
