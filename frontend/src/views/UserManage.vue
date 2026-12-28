<template>
  <div class="user-manage-page">
    <!-- 筛选栏与新增按钮卡片 -->
    <div class="page-card">
      <div class="page-header-bar">
        <div>
          <h3 class="page-title">医生与系统账号管理</h3>
          <p class="page-desc">管理系统登录账号、角色权限、启停状态及医生数据交接（仅管理员可见）</p>
        </div>
        <el-button type="primary" @click="openCreateDialog">
          <el-icon><Plus /></el-icon>
          <span>新增用户</span>
        </el-button>
      </div>

      <el-form :inline="true" :model="query" class="filter-form" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="账号 / 姓名"
            clearable
            style="width: 180px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item label="科室">
          <el-select
            v-model="query.department"
            placeholder="全部科室"
            clearable
            filterable
            allow-create
            style="width: 180px"
            @change="handleSearch"
          >
            <el-option
              v-for="dept in departmentOptions"
              :key="dept"
              :label="dept"
              :value="dept"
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
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 用户列表表格与分页卡片 -->
    <div class="page-card">
      <el-table v-loading="loading" :data="userList" border stripe style="width: 100%">
        <el-table-column prop="username" label="账号" min-width="120" show-overflow-tooltip />
        <el-table-column prop="realName" label="姓名" min-width="100" show-overflow-tooltip />
        <el-table-column prop="department" label="科室" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.department || '-' }}</template>
        </el-table-column>
        <el-table-column prop="title" label="职称" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.title || '-' }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="联系电话" min-width="130">
          <template #default="{ row }">{{ row.phone || '-' }}</template>
        </el-table-column>
        <el-table-column prop="role" label="角色" width="110" align="center">
          <template #default="{ row }">
            <el-tag
              :type="row.role === 'ADMIN' ? undefined : 'primary'"
              :style="row.role === 'ADMIN' ? adminTagStyle : undefined"
              effect="light"
            >
              {{ row.role === 'ADMIN' ? 'ADMIN' : 'DOCTOR' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status === 1"
              active-text="启用"
              inactive-text="禁用"
              inline-prompt
              @change="(val) => handleStatusChange(row, val)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="168" show-overflow-tooltip>
          <template #default="{ row }">{{ row.createdAt || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEditDialog(row)">编辑</el-button>
            <el-button
              v-if="row.role === 'DOCTOR'"
              link
              type="success"
              size="small"
              @click="openTransferDialog(row)"
            >
              数据交接
            </el-button>
            <el-button link type="warning" size="small" @click="handleResetPassword(row)">
              重置密码
            </el-button>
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

    <!-- 新增 / 编辑用户共用弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="isEdit ? '编辑用户资料' : '新增用户账号'"
      width="520px"
      :close-on-click-modal="false"
      @closed="handleDialogClosed"
    >
      <el-form ref="userFormRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="登录账号" prop="username">
          <el-input
            v-model="form.username"
            :disabled="isEdit"
            placeholder="3~50 位登录账号"
            maxlength="50"
          />
        </el-form-item>
        <el-form-item v-if="!isEdit" label="初始密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="6~32 位初始密码"
            maxlength="32"
          />
        </el-form-item>
        <el-form-item label="真实姓名" prop="realName">
          <el-input v-model="form.realName" placeholder="请输入真实姓名" maxlength="50" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-select v-model="form.role" placeholder="请选择角色" style="width: 100%">
            <el-option label="医生（DOCTOR）" value="DOCTOR" />
            <el-option label="管理员（ADMIN）" value="ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属科室" prop="department">
          <el-input v-model="form.department" placeholder="不填默认：全科" maxlength="50" />
        </el-form-item>
        <el-form-item label="职称" prop="title">
          <el-input v-model="form.title" placeholder="不填默认：主治医师" maxlength="50" />
        </el-form-item>
        <el-form-item label="联系电话" prop="phone">
          <el-input
            v-model="form.phone"
            placeholder="脱敏回显值不修改则保留原号码"
            maxlength="20"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isEdit ? '保存修改' : '确认创建' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 医生数据交接弹窗 -->
    <el-dialog
      v-model="transferDialogVisible"
      title="医生数据交接"
      width="620px"
      :close-on-click-modal="false"
      @closed="handleTransferDialogClosed"
    >
      <div v-loading="transferLoading" class="transfer-dialog-body">
        <template v-if="transferSummary">
          <el-descriptions :column="2" border size="small" class="transfer-summary-desc">
            <el-descriptions-item label="源医生">
              {{ transferSummary.realName || transferSummary.username }}
              <span class="muted-inline">（{{ transferSummary.username }}）</span>
            </el-descriptions-item>
            <el-descriptions-item label="账号状态">
              <el-tag :type="transferSummary.status === 1 ? 'success' : 'info'" size="small">
                {{ transferSummary.status === 1 ? '启用' : '禁用' }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="所属科室" :span="2">
              {{ transferSummary.department || '未填写' }}
            </el-descriptions-item>
            <el-descriptions-item label="在用患者数">
              <span class="count-strong">{{ transferSummary.activePatientCount ?? 0 }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="在用病历数">
              <span class="count-strong">{{ transferSummary.activeRecordCount ?? 0 }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="排除已删患者">
              {{ transferSummary.deletedPatientCount ?? 0 }}
            </el-descriptions-item>
            <el-descriptions-item label="排除已删病历">
              {{ transferSummary.deletedRecordCount ?? 0 }}
            </el-descriptions-item>
          </el-descriptions>

          <el-alert
            v-if="Number(transferSummary.analyzingRecordCount || 0) > 0"
            type="error"
            show-icon
            :closable="false"
            class="transfer-alert"
            :title="`存在 ${transferSummary.analyzingRecordCount} 份正在分析中（ANALYZING）的病历，请等待分析完成后再交接。`"
          />

          <el-alert
            v-if="Number(transferSummary.ownershipConflictCount || 0) > 0"
            type="error"
            show-icon
            :closable="false"
            class="transfer-alert"
            :title="`检测到 ${transferSummary.ownershipConflictCount} 份归属异常冲突病历（如关联他人/已删患者，或患者存在他人病历），暂不可整批交接。`"
          />

          <el-alert
            v-if="isNoActiveData && !hasBlockingIssue"
            type="info"
            show-icon
            :closable="false"
            class="transfer-alert"
            title="该医生名下当前没有在用患者或病历，无需交接。"
          />
        </template>

        <el-alert
          v-if="transferConflictMsg"
          type="warning"
          show-icon
          :closable="false"
          class="transfer-alert"
          :title="transferConflictMsg"
        />

        <el-form
          ref="transferFormRef"
          :model="transferForm"
          :rules="transferRules"
          label-width="96px"
          class="transfer-form"
        >
          <el-form-item label="接收医生" prop="targetUserId">
            <el-select
              v-model="transferForm.targetUserId"
              placeholder="请选择启用状态的目标医生"
              filterable
              clearable
              style="width: 100%"
              :disabled="hasBlockingIssue || isNoActiveData"
              @change="handleTargetDoctorChange"
            >
              <el-option
                v-for="doc in candidateDoctors"
                :key="doc.id"
                :label="formatDoctorLabel(doc)"
                :value="doc.id"
              />
            </el-select>
            <div v-if="!transferLoading && candidateDoctors.length === 0" class="form-hint">
              当前没有其他启用状态的医生可供接收
            </div>
          </el-form-item>

          <el-form-item label="交接原因" prop="reason">
            <el-select
              v-model="transferForm.reason"
              placeholder="请选择交接原因"
              style="width: 100%"
              :disabled="hasBlockingIssue || isNoActiveData"
            >
              <el-option
                v-for="item in transferReasonOptions"
                :key="item"
                :label="item"
                :value="item"
              />
            </el-select>
          </el-form-item>

          <template v-if="isCrossDepartment">
            <el-alert
              type="warning"
              show-icon
              :closable="false"
              class="transfer-alert"
              :title="`跨科室交接确认：源科室「${sourceDepartmentLabel}」→ 目标科室「${targetDepartmentLabel}」`"
              description="源医生与目标医生科室不一致或存在科室缺失，请核实后勾选下方确认框。"
            />
            <el-form-item label="跨科室确认">
              <el-checkbox v-model="transferForm.confirmCrossDepartment">
                我已核实并确认进行跨科室数据交接
              </el-checkbox>
            </el-form-item>
          </template>
        </el-form>

        <div class="transfer-note">
          说明：仅交接在用（未删除）患者与病历；不修改历史病历版本作者、报告创建人/复核人及私人问答归属。
        </div>
      </div>

      <template #footer>
        <div class="transfer-footer">
          <el-button
            :disabled="transferLoading || transferSubmitting || !transferSource"
            @click="refreshTransferSummary(true)"
          >
            <el-icon><Refresh /></el-icon>
            <span>刷新概览</span>
          </el-button>
          <div class="transfer-footer-actions">
            <el-button @click="transferDialogVisible = false">取消</el-button>
            <el-button
              type="primary"
              :loading="transferSubmitting"
              :disabled="isTransferSubmitDisabled"
              @click="handleTransferSubmit"
            >
              确认交接
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import {
  createUser,
  pageUsers,
  resetUserPassword,
  updateUser,
  updateUserStatus
} from '../api/user'
import { getUserOwnershipSummary, transferUserData } from '../api/admin'
import { loadActiveDoctorCandidates } from '../utils/doctorCandidates'

const route = useRoute()
const authStore = useAuthStore()

const departmentOptions = [
  '全科',
  '心血管内科',
  '呼吸内科',
  '消化内科',
  '神经内科',
  '内分泌科',
  '骨科',
  '急诊科',
  '信息科'
]

const transferReasonOptions = ['离职', '调岗', '停用', '其他']

const adminTagStyle = {
  backgroundColor: '#f3e8ff',
  color: '#7c3aed',
  borderColor: '#d8b4fe'
}

// 查询条件与列表状态
const query = reactive({
  pageNum: 1,
  pageSize: 10,
  keyword: '',
  department: '',
  status: undefined
})
const userList = ref([])
const total = ref(0)
const loading = ref(false)

/** 加载当前页用户数据 */
async function loadUsers() {
  loading.value = true
  try {
    const params = {
      pageNum: query.pageNum,
      pageSize: query.pageSize
    }
    if (query.keyword && query.keyword.trim()) {
      params.keyword = query.keyword.trim()
    }
    if (query.department && query.department.trim()) {
      params.department = query.department.trim()
    }
    if (query.status !== undefined && query.status !== null && query.status !== '') {
      params.status = query.status
    }
    const data = await pageUsers(params)
    userList.value = data?.list || []
    total.value = Number(data?.total || 0)
    query.pageNum = Number(data?.pageNum || query.pageNum)
    query.pageSize = Number(data?.pageSize || query.pageSize)
  } catch (e) {
    // 全局拦截器已统一弹出错误提示
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadUsers()
}

function handleReset() {
  query.keyword = ''
  query.department = ''
  query.status = undefined
  query.pageNum = 1
  query.pageSize = 10
  loadUsers()
}

function handleSizeChange() {
  query.pageNum = 1
  loadUsers()
}

function handleCurrentChange() {
  loadUsers()
}

// 新增 / 编辑弹窗表单
const dialogVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const editingId = ref(null)
const editingRow = ref(null)
const userFormRef = ref(null)

const form = reactive({
  username: '',
  password: '',
  realName: '',
  role: 'DOCTOR',
  department: '',
  title: '',
  phone: ''
})

const formRules = {
  username: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    { min: 3, max: 50, message: '用户名长度须为 3~50 位', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度须为 6~32 位', trigger: 'blur' }
  ],
  realName: [
    { required: true, message: '请输入真实姓名', trigger: 'blur' },
    { max: 50, message: '姓名长度不能超过 50 位', trigger: 'blur' }
  ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  department: [{ max: 50, message: '科室长度不能超过 50 位', trigger: 'blur' }],
  title: [{ max: 50, message: '职称长度不能超过 50 位', trigger: 'blur' }],
  phone: [{ max: 20, message: '手机号长度不能超过 20 位', trigger: 'blur' }]
}

function resetFormData() {
  form.username = ''
  form.password = ''
  form.realName = ''
  form.role = 'DOCTOR'
  form.department = ''
  form.title = ''
  form.phone = ''
}

function handleDialogClosed() {
  resetFormData()
  userFormRef.value?.clearValidate()
}

function openCreateDialog() {
  isEdit.value = false
  editingId.value = null
  editingRow.value = null
  resetFormData()
  dialogVisible.value = true
  nextTick(() => userFormRef.value?.clearValidate())
}

function openEditDialog(row) {
  isEdit.value = true
  editingId.value = row.id
  editingRow.value = { ...row }
  form.username = row.username || ''
  form.password = ''
  form.realName = row.realName || ''
  form.role = row.role || 'DOCTOR'
  form.department = row.department || ''
  form.title = row.title || ''
  form.phone = row.phone || ''
  dialogVisible.value = true
  nextTick(() => userFormRef.value?.clearValidate())
}

async function handleSubmit() {
  if (submitting.value || !userFormRef.value) {
    return
  }
  try {
    await userFormRef.value.validate()
  } catch (e) {
    return
  }

  submitting.value = true
  try {
    if (isEdit.value) {
      await updateUser(editingId.value, {
        realName: form.realName.trim(),
        department: form.department.trim() || null,
        title: form.title.trim() || null,
        phone: form.phone && form.phone.trim() ? form.phone.trim() : null,
        role: form.role || 'DOCTOR'
      })
      ElMessage.success('修改成功')
    } else {
      await createUser({
        username: form.username.trim(),
        password: form.password,
        realName: form.realName.trim(),
        department: form.department.trim() || null,
        title: form.title.trim() || null,
        phone: form.phone && form.phone.trim() ? form.phone.trim() : null,
        role: form.role || 'DOCTOR'
      })
      ElMessage.success('创建成功')
    }
    dialogVisible.value = false
    loadUsers()
  } catch (e) {
    // F04：医生名下仍有在用患者/病历时拦截角色变更为管理员，引导管理员先完成数据交接
    if (isEdit.value && e?.code === 409 && e?.data?.conflictType === 'HAS_ACTIVE_DATA' && editingRow.value) {
      const targetRow = { ...editingRow.value }
      try {
        await ElMessageBox.confirm(
          `${e.message}。是否立即打开数据交接弹窗处理该医生名下在用数据？`,
          '需先交接在用数据',
          { type: 'warning', confirmButtonText: '去交接数据', cancelButtonText: '取消' }
        )
        dialogVisible.value = false
        openTransferDialog(targetRow)
      } catch (cancelErr) {
        // 管理员取消引导，留在编辑弹窗
      }
    }
    // 其他业务错误（如 409 用户名已存在）已由全局拦截器提示
  } finally {
    submitting.value = false
  }
}

/** 启停开关：禁用医生成功后查询在用数据并引导发起数据交接 */
async function handleStatusChange(row, enabled) {
  const targetStatus = enabled ? 1 : 0
  if (targetStatus === 0 && row.id === authStore.userInfo?.id) {
    ElMessage.warning('不能禁用当前登录的管理员账号')
    return
  }
  if (targetStatus === 0) {
    try {
      await ElMessageBox.confirm(
        `确认禁用账号「${row.username}」吗？禁用后该用户将立即无法登录系统。`,
        '禁用账号确认',
        { type: 'warning', confirmButtonText: '确认禁用', cancelButtonText: '取消' }
      )
    } catch (e) {
      return
    }
  }

  try {
    await updateUserStatus(row.id, targetStatus)
    ElMessage.success(targetStatus === 1 ? '账号已启用' : '账号已禁用')
    loadUsers()
  } catch (e) {
    // 失败刷新列表以还原开关展示（全局拦截器已弹错误提示）
    loadUsers()
    return
  }

  // 停用医生后尝试查询名下在用数据，存在则引导立即发起数据交接
  if (targetStatus === 0 && row.role === 'DOCTOR') {
    try {
      const summary = await getUserOwnershipSummary(row.id)
      const patientCount = Number(summary?.activePatientCount || 0)
      const recordCount = Number(summary?.activeRecordCount || 0)
      if (patientCount > 0 || recordCount > 0) {
        try {
          await ElMessageBox.confirm(
            `该医生名下仍有 ${patientCount} 名患者、${recordCount} 份病历，是否立即发起数据交接？`,
            '数据交接引导',
            { type: 'warning', confirmButtonText: '立即交接', cancelButtonText: '暂不处理' }
          )
          openTransferDialog({ ...row, status: 0 }, summary)
        } catch (cancelErr) {
          // 管理员暂不处理交接
        }
      }
    } catch (e) {
      // 概览查询失败不阻断已完成的账号禁用操作
    }
  }
}

/** 重置指定用户密码为 123456 */
async function handleResetPassword(row) {
  try {
    await ElMessageBox.confirm(
      `确认将该用户（${row.realName || row.username}）密码重置为 123456？`,
      '重置密码确认',
      { type: 'warning', confirmButtonText: '确认重置', cancelButtonText: '取消' }
    )
  } catch (e) {
    return
  }
  try {
    await resetUserPassword(row.id)
    ElMessage.success('密码已重置为 123456')
  } catch (e) {
    // 全局拦截器已提示错误
  }
}

// ======================= 医生数据交接逻辑 =======================
const transferDialogVisible = ref(false)
const transferLoading = ref(false)
const transferSubmitting = ref(false)
const transferSource = ref(null)
const transferSummary = ref(null)
const transferConflictMsg = ref('')
const candidateDoctors = ref([])
const transferFormRef = ref(null)

const transferForm = reactive({
  targetUserId: undefined,
  reason: '',
  confirmCrossDepartment: false
})

const transferRules = {
  targetUserId: [{ required: true, message: '请选择目标接收医生', trigger: 'change' }],
  reason: [{ required: true, message: '请选择交接原因', trigger: 'change' }]
}

const selectedTargetDoctor = computed(() =>
  candidateDoctors.value.find((doc) => doc.id === transferForm.targetUserId) || null
)

const sourceDepartmentLabel = computed(() => {
  const dept = (transferSummary.value?.department || '').trim()
  return dept || '未填写'
})

const targetDepartmentLabel = computed(() => {
  const dept = (selectedTargetDoctor.value?.department || '').trim()
  return dept || '未填写'
})

const isCrossDepartment = computed(() => {
  if (!transferSummary.value || !selectedTargetDoctor.value) {
    return false
  }
  const srcDept = (transferSummary.value.department || '').trim()
  const tgtDept = (selectedTargetDoctor.value.department || '').trim()
  return !srcDept || !tgtDept || srcDept !== tgtDept
})

const hasBlockingIssue = computed(() => {
  const s = transferSummary.value
  if (!s) {
    return false
  }
  return Number(s.analyzingRecordCount || 0) > 0 || Number(s.ownershipConflictCount || 0) > 0
})

const isNoActiveData = computed(() => {
  const s = transferSummary.value
  if (!s) {
    return false
  }
  return Number(s.activePatientCount || 0) === 0 && Number(s.activeRecordCount || 0) === 0
})

const isTransferSubmitDisabled = computed(() => {
  if (transferLoading.value || !transferSummary.value) {
    return true
  }
  if (hasBlockingIssue.value || isNoActiveData.value) {
    return true
  }
  if (isCrossDepartment.value && !transferForm.confirmCrossDepartment) {
    return true
  }
  return false
})

function formatDoctorLabel(doc) {
  const name = doc.realName || doc.username
  const dept = doc.department || '未填写科室'
  return `${name}（${doc.username} · ${dept}）`
}

function handleTargetDoctorChange() {
  transferForm.confirmCrossDepartment = false
}

function handleTransferDialogClosed() {
  transferSource.value = null
  transferSummary.value = null
  transferConflictMsg.value = ''
  candidateDoctors.value = []
  transferForm.targetUserId = undefined
  transferForm.reason = ''
  transferForm.confirmCrossDepartment = false
  transferFormRef.value?.clearValidate()
}

/** 按 total 分页加载全部启用状态的候选接收医生并按 ID 去重（修复 F05） */
async function loadCandidateDoctors(sourceId) {
  candidateDoctors.value = await loadActiveDoctorCandidates(pageUsers, {
    excludeUserId: sourceId
  })
}

/** 打开数据交接弹窗 */
async function openTransferDialog(row, preloadedSummary = null) {
  transferSource.value = {
    id: row.id,
    username: row.username,
    realName: row.realName,
    department: row.department,
    status: row.status
  }
  transferSummary.value = preloadedSummary
  transferConflictMsg.value = ''
  transferForm.targetUserId = undefined
  transferForm.reason = ''
  transferForm.confirmCrossDepartment = false
  transferDialogVisible.value = true
  transferLoading.value = true
  nextTick(() => transferFormRef.value?.clearValidate())

  try {
    const [summary] = await Promise.all([
      preloadedSummary ? Promise.resolve(preloadedSummary) : getUserOwnershipSummary(row.id),
      loadCandidateDoctors(row.id)
    ])
    transferSummary.value = summary
    if (summary) {
      transferSource.value = {
        id: summary.userId ?? row.id,
        username: summary.username ?? row.username,
        realName: summary.realName ?? row.realName,
        department: summary.department ?? row.department,
        status: summary.status ?? row.status
      }
    }
  } catch (e) {
    // 全局拦截器已提示加载失败原因
  } finally {
    transferLoading.value = false
  }
}

/** 重新加载源医生数据概览，并清空跨科室确认状态 */
async function refreshTransferSummary(clearConflict = false) {
  if (!transferSource.value) {
    return
  }
  transferLoading.value = true
  transferForm.confirmCrossDepartment = false
  if (clearConflict) {
    transferConflictMsg.value = ''
  }
  try {
    const [summary] = await Promise.all([
      getUserOwnershipSummary(transferSource.value.id),
      loadCandidateDoctors(transferSource.value.id)
    ])
    transferSummary.value = summary
    // 若当前选中的目标医生已不再可用，则清空选择
    if (
      transferForm.targetUserId &&
      !candidateDoctors.value.some((d) => d.id === transferForm.targetUserId)
    ) {
      transferForm.targetUserId = undefined
    }
  } catch (e) {
    // 全局拦截器已提示
  } finally {
    transferLoading.value = false
  }
}

/** 提交数据交接（支持跨科室确认后单次重试及各类 409 冲突刷新） */
async function executeTransferRequest(confirmCrossDept, allowCrossRetry) {
  const payload = {
    targetUserId: transferForm.targetUserId,
    reason: transferForm.reason,
    expectedPatientCount: Number(transferSummary.value?.activePatientCount || 0),
    expectedRecordCount: Number(transferSummary.value?.activeRecordCount || 0),
    confirmCrossDepartment: Boolean(confirmCrossDept)
  }

  try {
    const res = await transferUserData(transferSource.value.id, payload)
    ElMessage.success(
      `数据交接成功：已交接 ${res?.transferredPatientCount ?? 0} 名患者、${res?.transferredRecordCount ?? 0} 份病历`
    )
    transferDialogVisible.value = false
    loadUsers()
  } catch (err) {
    if (err?.code === 409) {
      const conflictType = err.data?.conflictType
      const conflictCount = err.data?.conflictCount
      if (conflictType === 'CROSS_DEPARTMENT' && allowCrossRetry) {
        try {
          await ElMessageBox.confirm(
            `源医生科室「${sourceDepartmentLabel.value}」与目标医生科室「${targetDepartmentLabel.value}」不一致或存在缺失，确认继续跨科室交接吗？`,
            '跨科室交接确认',
            { type: 'warning', confirmButtonText: '确认跨科室交接', cancelButtonText: '取消' }
          )
        } catch (cancelErr) {
          return
        }
        transferForm.confirmCrossDepartment = true
        await executeTransferRequest(true, false)
        return
      }

      let tip = err.message || '数据状态冲突，已刷新概览，请核对后再试'
      if (conflictType === 'ANALYZING') {
        tip = conflictCount !== null && conflictCount !== undefined
          ? `存在 ${conflictCount} 份分析中（ANALYZING）病历，暂不可交接，已刷新概览`
          : (err.message || '存在分析中病历，暂不可交接，已刷新概览')
        ElMessage.error(tip)
      } else if (conflictType === 'OWNERSHIP_CONFLICT') {
        tip = conflictCount !== null && conflictCount !== undefined
          ? `检测到 ${conflictCount} 份归属异常冲突病历，暂不可整批交接，已刷新概览`
          : (err.message || '存在归属异常冲突，暂不可整批交接，已刷新概览')
        ElMessage.error(tip)
      } else if (conflictType === 'STALE_PREVIEW') {
        tip = err.message || '名下在用数据数量已变化，已自动刷新最新概览，请核对后重新提交'
        ElMessage.warning(tip)
      } else {
        ElMessage.error(tip)
      }
      transferConflictMsg.value = tip
      await refreshTransferSummary(false)
      return
    }
    ElMessage.error(err?.message || '数据交接失败')
  }
}

async function handleTransferSubmit() {
  if (transferSubmitting.value || !transferFormRef.value || !transferSource.value || !transferSummary.value) {
    return
  }
  try {
    await transferFormRef.value.validate()
  } catch (e) {
    return
  }
  if (isCrossDepartment.value && !transferForm.confirmCrossDepartment) {
    ElMessage.warning('请先勾选确认跨科室数据交接')
    return
  }

  transferSubmitting.value = true
  transferConflictMsg.value = ''
  try {
    await executeTransferRequest(transferForm.confirmCrossDepartment, true)
  } finally {
    transferSubmitting.value = false
  }
}

/** 支持从回收站停用提醒通过 ?transferUserId=xxx 直接打开交接弹窗 */
async function tryOpenTransferFromQuery() {
  const raw = route.query.transferUserId
  if (!raw || typeof raw !== 'string' || !/^\d+$/.test(raw.trim())) {
    return
  }
  const targetId = Number(raw.trim())
  if (targetId <= 0) {
    return
  }
  try {
    const summary = await getUserOwnershipSummary(targetId)
    if (summary) {
      openTransferDialog(
        {
          id: summary.userId ?? targetId,
          username: summary.username,
          realName: summary.realName,
          department: summary.department,
          status: summary.status
        },
        summary
      )
    }
  } catch (e) {
    // 非医生或用户不存在时全局拦截器已提示
  }
}

onMounted(() => {
  loadUsers()
  tryOpenTransferFromQuery()
})
</script>

<style scoped>
.page-desc {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--text-muted);
}

.filter-form {
  margin-top: 8px;
  margin-bottom: -18px;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.transfer-dialog-body {
  min-height: 180px;
}

.transfer-summary-desc {
  margin-bottom: 14px;
}

.muted-inline {
  color: var(--text-muted);
  font-size: 12px;
}

.count-strong {
  font-weight: 600;
  color: var(--text-main);
}

.transfer-alert {
  margin-bottom: 12px;
}

.transfer-form {
  margin-top: 12px;
}

.form-hint {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 4px;
}

.transfer-note {
  font-size: 12px;
  color: var(--text-muted);
  line-height: 1.6;
  margin-top: 4px;
}

.transfer-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.transfer-footer-actions {
  display: flex;
  gap: 8px;
}
</style>
