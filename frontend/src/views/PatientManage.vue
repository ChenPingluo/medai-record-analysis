<template>
  <div class="patient-manage-page">
    <!-- 顶部搜索与操作卡片 -->
    <div class="page-card">
      <div class="page-header-bar" style="margin-bottom: 0">
        <el-form inline class="search-form" @submit.prevent>
          <el-form-item label="关键字">
            <el-input
              v-model="query.keyword"
              placeholder="搜索姓名 / 编号 / 手机号"
              clearable
              style="width: 260px"
              :prefix-icon="'Search'"
              @keyup.enter="handleSearch"
              @clear="handleSearch"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" plain :loading="loading" @click="handleSearch">查询</el-button>
            <el-button :disabled="loading" @click="handleReset">重置</el-button>
          </el-form-item>
        </el-form>
        <el-button type="primary" @click="openCreateDialog">
          <el-icon style="margin-right: 4px"><Plus /></el-icon>新建患者
        </el-button>
      </div>
    </div>

    <!-- 患者列表卡片 -->
    <div class="page-card">
      <el-table v-loading="loading" :data="tableData" border stripe style="width: 100%">
        <el-table-column prop="patientNo" label="患者编号" width="150" show-overflow-tooltip />
        <el-table-column prop="name" label="姓名" width="110">
          <template #default="{ row }">
            <strong>{{ row.name }}</strong>
          </template>
        </el-table-column>
        <el-table-column label="性别" width="85" align="center">
          <template #default="{ row }">
            <el-tag :type="genderTagType(row.gender)" effect="plain" size="small">
              {{ genderLabel(row.gender) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="年龄" width="80" align="center">
          <template #default="{ row }">
            {{ row.age != null ? row.age + ' 岁' : '-' }}
          </template>
        </el-table-column>
        <el-table-column label="手机号（脱敏）" width="135">
          <template #default="{ row }">{{ row.phone || '-' }}</template>
        </el-table-column>
        <el-table-column label="身份证号（脱敏）" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.idCard || '-' }}</template>
        </el-table-column>
        <el-table-column label="过敏史" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="hasAllergyRisk(row.allergyHistory)" class="allergy-danger">{{ row.allergyHistory }}</span>
            <span v-else class="text-muted">{{ row.allergyHistory || '无明确过敏史' }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="authStore.isAdmin" label="归属医生" min-width="155" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="owner-cell">
              <span>{{ row.creatorName || (row.creatorId != null ? `ID: ${row.creatorId}` : '-') }}</span>
              <el-tag
                v-if="isNonDoctorOwner(row)"
                type="danger"
                effect="light"
                size="small"
              >
                非医生待纠正
              </el-tag>
              <el-tag
                v-else-if="row.creatorStatus === 0"
                type="warning"
                effect="light"
                size="small"
              >
                已停用
              </el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="病历数" width="85" align="center">
          <template #default="{ row }">{{ row.recordCount || 0 }} 份</template>
        </el-table-column>
        <el-table-column label="操作" :width="authStore.isAdmin ? 290 : 225" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openHistoryDrawer(row)">历史病历</el-button>
            <el-button link type="primary" size="small" @click="openEditDialog(row)">编辑</el-button>
            <el-button
              v-if="authStore.isAdmin && isNonDoctorOwner(row)"
              link
              type="warning"
              size="small"
              @click="openAssignOwnerDialog(row)"
            >
              纠正归属
            </el-button>
            <el-button
              link
              type="danger"
              size="small"
              :loading="deletingId === row.id"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无患者档案，点击右上角「新建患者」开始录入" :image-size="90" />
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

    <!-- 新建 / 编辑患者弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新建患者' : '编辑患者档案'"
      width="580px"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        v-loading="detailLoading"
        :model="form"
        :rules="rules"
        label-width="92px"
      >
        <el-form-item
          v-if="authStore.isAdmin && dialogMode === 'create'"
          label="归属医生"
          prop="creatorId"
        >
          <el-select
            v-model="form.creatorId"
            :loading="doctorCandidatesLoading"
            filterable
            clearable
            placeholder="请选择启用状态的归属医生"
            style="width: 100%"
          >
            <el-option
              v-for="doc in doctorCandidates"
              :key="doc.id"
              :label="formatDoctorLabel(doc)"
              :value="doc.id"
            />
          </el-select>
          <div class="masked-tip">
            管理员代建档案须指定启用医生作为主管医生；操作记录将保留当前管理员审计信息
          </div>
          <div v-if="!doctorCandidatesLoading && doctorCandidates.length === 0" class="assign-empty-hint">
            当前暂无启用状态的医生，请先在用户管理中启用或新建医生账号
          </div>
        </el-form-item>
        <el-form-item v-else-if="authStore.isAdmin && dialogMode === 'edit'" label="当前归属">
          <div class="owner-readonly-row">
            <span>{{ editingOwnerLabel }}</span>
            <el-tag v-if="editingOwnerNonDoctor" type="danger" size="small" effect="light">
              非医生待纠正
            </el-tag>
          </div>
          <div v-if="editingOwnerNonDoctor" class="masked-tip">
            请关闭弹窗后点击列表中「纠正归属」按钮转交至启用医生
          </div>
        </el-form-item>
        <el-form-item label="患者姓名" prop="name">
          <el-input v-model="form.name" maxlength="50" placeholder="请输入患者姓名" clearable />
        </el-form-item>
        <el-form-item label="性别" prop="gender">
          <el-radio-group v-model="form.gender">
            <el-radio value="MALE">男</el-radio>
            <el-radio value="FEMALE">女</el-radio>
            <el-radio value="UNKNOWN">未知</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="年龄" prop="age">
          <el-input-number v-model="form.age" :min="0" :max="150" controls-position="right" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" maxlength="20" placeholder="请输入联系电话（如 13812345678）" clearable />
          <div v-if="isPhoneMasked" class="masked-tip">脱敏展示，未修改则保留原号码</div>
        </el-form-item>
        <el-form-item label="身份证号" prop="idCard">
          <el-input v-model="form.idCard" maxlength="32" placeholder="请输入身份证号" clearable />
          <div v-if="isIdCardMasked" class="masked-tip">脱敏展示，未修改则保留原号码</div>
        </el-form-item>
        <el-form-item label="过敏史" prop="allergyHistory">
          <el-input
            v-model="form.allergyHistory"
            type="textarea"
            :rows="2"
            maxlength="500"
            placeholder="如：青霉素过敏、阿司匹林不耐受；无请填‘无明确过敏史’"
          />
        </el-form-item>
        <el-form-item label="既往病史" prop="pastHistory">
          <el-input
            v-model="form.pastHistory"
            type="textarea"
            :rows="3"
            maxlength="1000"
            placeholder="请填写既往慢性病史、手术史、家族史等（可留空）"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 历史病历抽屉 -->
    <el-drawer
      v-model="drawerVisible"
      size="560px"
      :title="'患者历史病历 - ' + (currentPatient?.name || '')"
    >
      <div v-if="currentPatient" class="patient-summary-box">
        <div class="summary-line">
          <span class="summary-name">{{ currentPatient.name }}</span>
          <span class="summary-no">{{ currentPatient.patientNo }}</span>
        </div>
        <div class="summary-meta">
          {{ genderLabel(currentPatient.gender) }} · {{ currentPatient.age != null ? currentPatient.age + ' 岁' : '年龄未知' }}
          <span v-if="currentPatient.phone"> · {{ currentPatient.phone }}</span>
        </div>
        <div class="summary-allergy">
          <el-tag
            :type="hasAllergyRisk(currentPatient.allergyHistory) ? 'danger' : 'success'"
            effect="light"
            size="small"
          >
            过敏史：{{ currentPatient.allergyHistory || '无明确过敏史' }}
          </el-tag>
        </div>
      </div>

      <div v-loading="recordsLoading" class="history-list-wrap">
        <template v-if="patientRecords.length > 0">
          <div v-for="item in patientRecords" :key="item.id" class="history-record-card">
            <div class="record-card-head">
              <span class="record-title" :title="item.title">{{ item.title }}</span>
              <div class="record-tags">
                <risk-tag :level="item.latestRiskLevel" />
                <status-tag :status="item.status" />
              </div>
            </div>
            <div class="record-card-meta">
              {{ item.visitDate || '-' }} · {{ item.department || '-' }} · {{ visitTypeLabel(item.visitType) }} ·
              <el-tag size="small" effect="plain" type="primary">v{{ item.currentVersionNo || 1 }}</el-tag>
              <span v-if="item.recordNo" class="record-no-text">（{{ item.recordNo }}）</span>
            </div>
            <div class="record-card-actions">
              <el-button size="small" @click="goEditRecord(item.id)">编辑</el-button>
              <el-button type="primary" size="small" @click="goRecordAnalysis(item)">
                {{ item.latestReportId ? '查看分析' : '发起分析' }}
              </el-button>
            </div>
          </div>
        </template>
        <el-empty v-else-if="!recordsLoading" description="该患者暂无历史病历记录" :image-size="90">
          <el-button
            v-if="authStore.isAdmin && isNonDoctorOwner(currentPatient)"
            type="warning"
            size="small"
            @click="openAssignOwnerDialog(currentPatient)"
          >
            先纠正患者归属
          </el-button>
          <el-button v-else type="primary" size="small" @click="goCreateRecordForPatient">为该患者新建病历</el-button>
        </el-empty>
      </div>
    </el-drawer>

    <!-- R02：管理员纠正非医生账号名下在用患者归属弹窗 -->
    <el-dialog
      v-model="assignDialogVisible"
      title="纠正患者归属医生"
      width="580px"
      :close-on-click-modal="false"
      @close="handleAssignDialogClosed"
      @closed="handleAssignDialogClosed"
    >
      <div v-loading="assignLoading" class="assign-dialog-body">
        <template v-if="assignSummary">
          <el-alert
            type="info"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            title="本操作仅纠正该在用患者及原归属名下同归属在用病历的主管医生，保留历史版本作者、报告复核人与问答归属，并同事务记录审计日志。"
          />
          <el-descriptions :column="2" border size="small" style="margin-bottom: 12px">
            <el-descriptions-item label="患者">
              {{ assignSummary.patientName }}（{{ assignSummary.patientNo }}）
            </el-descriptions-item>
            <el-descriptions-item label="原归属账号">
              {{ assignSummary.currentOwnerName || `ID: ${assignSummary.currentOwnerId}` }}
              <el-tag size="small" type="danger" effect="light" style="margin-left: 6px">
                {{ assignSummary.currentOwnerRole || '账号缺失' }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="待同步纠正病历">
              <strong>{{ assignSummary.sameOwnerActiveRecordCount ?? 0 }}</strong> 份
            </el-descriptions-item>
            <el-descriptions-item label="排除已删病历">
              {{ assignSummary.deletedRecordCount ?? 0 }} 份
            </el-descriptions-item>
          </el-descriptions>

          <el-alert
            v-if="Number(assignSummary.otherDoctorActiveRecordCount || 0) > 0"
            type="error"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            :title="`存在 ${assignSummary.otherDoctorActiveRecordCount} 份非原归属负责的在用病历，请先人工核对处理后再纠正归属。`"
          />
          <el-alert
            v-if="Number(assignSummary.analyzingRecordCount || 0) > 0"
            type="error"
            show-icon
            :closable="false"
            style="margin-bottom: 12px"
            :title="`存在 ${assignSummary.analyzingRecordCount} 份分析中（ANALYZING）病历，请等待分析完成后再纠正归属。`"
          />
        </template>

        <el-alert
          v-if="assignConflictMsg"
          type="warning"
          show-icon
          :closable="false"
          style="margin-bottom: 12px"
          :title="assignConflictMsg"
        />

        <el-form
          ref="assignFormRef"
          :model="assignForm"
          :rules="assignRules"
          label-width="96px"
        >
          <el-form-item label="接管医生" prop="targetDoctorId">
            <el-select
              v-model="assignForm.targetDoctorId"
              filterable
              clearable
              placeholder="请选择启用状态的医生"
              style="width: 100%"
              :disabled="assignHasBlockingIssue"
            >
              <el-option
                v-for="doc in doctorCandidates"
                :key="doc.id"
                :label="formatDoctorLabel(doc)"
                :value="doc.id"
              />
            </el-select>
            <div v-if="!assignLoading && doctorCandidates.length === 0" class="assign-empty-hint">
              当前暂无启用状态的医生可供接管，请先在用户管理中启用或新建医生账号
            </div>
          </el-form-item>
          <el-form-item label="纠正原因" prop="reason">
            <el-select
              v-model="assignForm.reason"
              placeholder="请选择纠正原因"
              style="width: 100%"
              :disabled="assignHasBlockingIssue"
            >
              <el-option v-for="item in assignReasonOptions" :key="item" :label="item" :value="item" />
            </el-select>
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <div class="assign-footer">
          <el-button
            :disabled="assignLoading || assignSubmitting || !assignTargetPatient"
            @click="() => refreshAssignSummary()"
          >
            刷新概览
          </el-button>
          <div>
            <el-button :disabled="assignSubmitting" @click="assignDialogVisible = false">取消</el-button>
            <el-button
              type="primary"
              :loading="assignSubmitting"
              :disabled="assignLoading || !assignSummary || assignHasBlockingIssue"
              @click="handleAssignOwnerSubmit"
            >
              确认纠正
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'
import { useAuthStore } from '../stores/auth'
import {
  createPatient,
  deletePatient,
  getPatient,
  listPatientRecords,
  pagePatients,
  updatePatient
} from '../api/patient'
import { pageUsers } from '../api/user'
import { assignPatientOwner, getPatientOwnershipSummary } from '../api/admin'
import { loadActiveDoctorCandidates } from '../utils/doctorCandidates'

const router = useRouter()
const authStore = useAuthStore()

// 列表查询状态
const loading = ref(false)
const tableData = ref([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10, keyword: '' })
const deletingId = ref(null)

// 新建/编辑弹窗状态
const dialogVisible = ref(false)
const dialogMode = ref('create')
const editingId = ref(null)
const submitting = ref(false)
const detailLoading = ref(false)
const formRef = ref(null)

const initialForm = () => ({
  creatorId: undefined,
  name: '',
  gender: 'UNKNOWN',
  age: 0,
  phone: '',
  idCard: '',
  allergyHistory: '无明确过敏史',
  pastHistory: ''
})
const form = reactive(initialForm())

// 管理员建档与归属纠正候选启用医生列表
const doctorCandidates = ref([])
const doctorCandidatesLoading = ref(false)
const editingOwnerInfo = ref({ id: null, name: '', role: '', status: null })

// R02 / R03：管理员纠正非医生名下在用患者归属弹窗状态与异步会话/请求序号
const assignReasonOptions = ['历史归属纠正', '建档纠正', '其他']
const assignDialogVisible = ref(false)
const assignLoading = ref(false)
const assignSubmitting = ref(false)
const assignTargetPatient = ref(null)
const assignSummary = ref(null)
const assignConflictMsg = ref('')
const assignFormRef = ref(null)
let assignSessionSeq = 0
let assignRequestSeq = 0
let assignSubmitSeq = 0
let doctorCandidatesSeq = 0
const assignForm = reactive({
  targetDoctorId: undefined,
  reason: '历史归属纠正'
})
const assignRules = {
  targetDoctorId: [{ required: true, message: '请选择接管医生', trigger: 'change' }],
  reason: [{ required: true, message: '请选择纠正原因', trigger: 'change' }]
}

const assignHasBlockingIssue = computed(() => {
  const s = assignSummary.value
  if (!s) return true
  if (s.currentOwnerRole === 'DOCTOR') return true
  return Number(s.otherDoctorActiveRecordCount || 0) > 0 || Number(s.analyzingRecordCount || 0) > 0
})

const editingOwnerNonDoctor = computed(
  () => editingOwnerInfo.value.role !== 'DOCTOR' && editingOwnerInfo.value.id != null
)
const editingOwnerLabel = computed(() => {
  const name = editingOwnerInfo.value.name || (editingOwnerInfo.value.id != null ? `ID: ${editingOwnerInfo.value.id}` : '-')
  return editingOwnerInfo.value.role ? `${name}（${editingOwnerInfo.value.role}）` : name
})

function isNonDoctorOwner(row) {
  return !!row && row.creatorRole !== 'DOCTOR'
}

function formatDoctorLabel(doc) {
  const name = doc.realName || doc.username
  const dept = doc.department || '未填写科室'
  return `${name}（${doc.username} · ${dept}）`
}

/** 分页加载全部启用状态医生候选人并去重（仅管理员，带请求序号防旧响应覆盖） */
async function ensureDoctorCandidates() {
  if (!authStore.isAdmin) return
  const reqSeq = ++doctorCandidatesSeq
  doctorCandidatesLoading.value = true
  try {
    const list = await loadActiveDoctorCandidates(pageUsers)
    if (reqSeq !== doctorCandidatesSeq) return
    doctorCandidates.value = list
  } catch (err) {
    if (reqSeq !== doctorCandidatesSeq) return
    doctorCandidates.value = []
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载启用医生列表失败')
    }
  } finally {
    if (reqSeq === doctorCandidatesSeq) {
      doctorCandidatesLoading.value = false
    }
  }
}

/** 校验指定会话是否仍为当前打开且匹配同一患者的归属纠正弹窗（R03） */
function isActiveAssignSession(sessionSeq, patientId) {
  return (
    sessionSeq === assignSessionSeq &&
    assignDialogVisible.value &&
    assignTargetPatient.value != null &&
    String(assignTargetPatient.value.id) === String(patientId)
  )
}

/** 校验指定概览请求是否仍为当前会话下最新发起的请求（R03） */
function isActiveAssignRequest(sessionSeq, requestSeq, patientId) {
  return requestSeq === assignRequestSeq && isActiveAssignSession(sessionSeq, patientId)
}

// 历史病历抽屉状态
const drawerVisible = ref(false)
const currentPatient = ref(null)
const recordsLoading = ref(false)
const patientRecords = ref([])

/** 允许已脱敏值（含 *）或不超长的数字串通过校验 */
function validatePhone(rule, value, callback) {
  if (!value) {
    callback()
    return
  }
  if (value.includes('*')) {
    callback()
    return
  }
  if (!/^[0-9+\-\s]{5,20}$/.test(value)) {
    callback(new Error('请输入有效的联系电话格式'))
  } else {
    callback()
  }
}

/** 身份证校验：脱敏值或常规身份证字符长度 */
function validateIdCard(rule, value, callback) {
  if (!value || value.includes('*')) {
    callback()
    return
  }
  if (!/^[0-9Xx]{15,18}$/.test(value)) {
    callback(new Error('请输入15~18位有效身份证号'))
  } else {
    callback()
  }
}

function validateCreatorId(rule, value, callback) {
  if (authStore.isAdmin && dialogMode.value === 'create' && !value) {
    callback(new Error('请选择归属医生'))
    return
  }
  callback()
}

const rules = {
  creatorId: [{ validator: validateCreatorId, trigger: 'change' }],
  name: [
    { required: true, message: '患者姓名不能为空', trigger: 'blur' },
    { min: 1, max: 50, message: '姓名长度须在 1~50 字之间', trigger: 'blur' }
  ],
  gender: [{ required: true, message: '请选择性别', trigger: 'change' }],
  age: [
    { required: true, message: '请输入年龄', trigger: 'blur' },
    { type: 'number', min: 0, max: 150, message: '年龄范围须在 0~150 之间', trigger: 'blur' }
  ],
  phone: [{ validator: validatePhone, trigger: 'blur' }],
  idCard: [{ validator: validateIdCard, trigger: 'blur' }]
}

const isPhoneMasked = computed(() => dialogMode.value === 'edit' && !!form.phone && form.phone.includes('*'))
const isIdCardMasked = computed(() => dialogMode.value === 'edit' && !!form.idCard && form.idCard.includes('*'))

function genderLabel(gender) {
  if (gender === 'MALE') return '男'
  if (gender === 'FEMALE') return '女'
  return '未知'
}

function genderTagType(gender) {
  if (gender === 'MALE') return 'primary'
  if (gender === 'FEMALE') return 'danger'
  return 'info'
}

function visitTypeLabel(type) {
  if (type === 'INPATIENT') return '住院'
  if (type === 'EMERGENCY') return '急诊'
  return '门诊'
}

function hasAllergyRisk(text) {
  if (!text) return false
  const trimmed = String(text).trim()
  return trimmed !== '' && trimmed !== '无明确过敏史' && !trimmed.startsWith('无明确')
}

/** 加载患者分页列表 */
async function loadData() {
  loading.value = true
  try {
    const params = {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword ? query.keyword.trim() : ''
    }
    const data = await pagePatients(params)
    tableData.value = (data && data.list) || []
    total.value = (data && data.total) || 0
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载患者列表失败')
    }
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadData()
}

function handleReset() {
  query.keyword = ''
  query.pageNum = 1
  loadData()
}

function handlePageChange(page) {
  query.pageNum = page
  loadData()
}

function handleSizeChange(size) {
  query.pageSize = size
  query.pageNum = 1
  loadData()
}

function resetFormFields() {
  Object.assign(form, initialForm())
  if (formRef.value) {
    formRef.value.clearValidate()
  }
}

function openCreateDialog() {
  dialogMode.value = 'create'
  editingId.value = null
  editingOwnerInfo.value = { id: null, name: '', role: '', status: null }
  dialogVisible.value = true
  resetFormFields()
  if (authStore.isAdmin) {
    ensureDoctorCandidates()
  }
}

async function openEditDialog(row) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  editingOwnerInfo.value = { id: null, name: '', role: '', status: null }
  dialogVisible.value = true
  resetFormFields()
  detailLoading.value = true
  try {
    const detail = await getPatient(row.id)
    form.name = detail.name || ''
    form.gender = detail.gender || 'UNKNOWN'
    form.age = detail.age != null ? detail.age : 0
    form.phone = detail.phone || ''
    form.idCard = detail.idCard || ''
    form.allergyHistory = detail.allergyHistory || '无明确过敏史'
    form.pastHistory = detail.pastHistory || ''
    editingOwnerInfo.value = {
      id: detail.creatorId,
      name: detail.creatorName || '',
      role: detail.creatorRole || '',
      status: detail.creatorStatus
    }
  } catch (err) {
    dialogVisible.value = false
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载患者详情失败')
    }
  } finally {
    detailLoading.value = false
  }
}

async function handleSubmit() {
  if (submitting.value) return
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    const payload = {
      name: form.name.trim(),
      gender: form.gender || 'UNKNOWN',
      age: form.age != null ? form.age : 0,
      phone: form.phone ? form.phone.trim() : null,
      idCard: form.idCard ? form.idCard.trim() : null,
      allergyHistory: form.allergyHistory ? form.allergyHistory.trim() : null,
      pastHistory: form.pastHistory ? form.pastHistory.trim() : null
    }
    if (dialogMode.value === 'create') {
      if (authStore.isAdmin) {
        payload.creatorId = form.creatorId
      }
      await createPatient(payload)
      ElMessage.success('创建成功')
    } else {
      await updatePatient(editingId.value, payload)
      ElMessage.success('修改成功')
    }
    dialogVisible.value = false
    loadData()
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '保存患者失败')
    }
  } finally {
    submitting.value = false
  }
}

/** 打开非医生账号名下在用患者归属纠正弹窗（R03：递增会话与请求序号使旧请求失效） */
async function openAssignOwnerDialog(row) {
  if (!authStore.isAdmin || !row?.id) return
  const patientId = row.id
  const sessionSeq = ++assignSessionSeq
  const requestSeq = ++assignRequestSeq
  assignSubmitSeq += 1
  assignTargetPatient.value = { ...row }
  assignSummary.value = null
  assignConflictMsg.value = ''
  assignSubmitting.value = false
  assignForm.targetDoctorId = undefined
  assignForm.reason = '历史归属纠正'
  assignDialogVisible.value = true
  assignLoading.value = true
  try {
    const [summary] = await Promise.all([
      getPatientOwnershipSummary(patientId),
      ensureDoctorCandidates()
    ])
    if (!isActiveAssignRequest(sessionSeq, requestSeq, patientId)) return
    if (!summary || summary.patientId == null || String(summary.patientId) !== String(patientId)) {
      throw new Error('返回的归属概览与当前患者不匹配，请重试')
    }
    assignSummary.value = summary
    if (summary.currentOwnerRole === 'DOCTOR') {
      assignConflictMsg.value = '该患者当前已归属医生账号，如需更换医生请前往用户管理执行数据交接。'
    }
  } catch (err) {
    if (!isActiveAssignRequest(sessionSeq, requestSeq, patientId)) return
    if (err.code === 401) return
    assignDialogVisible.value = false
    handleAssignDialogClosed()
    ElMessage.error(err.message || '获取患者归属概览失败')
    loadData()
  } finally {
    if (isActiveAssignRequest(sessionSeq, requestSeq, patientId)) {
      assignLoading.value = false
    }
  }
}

/** 刷新当前选中患者的归属纠正概览（R03/R04：仅最新且同会话请求可写回；自动刷新保留冲突提示，失败清空旧概览） */
async function refreshAssignSummary(options = {}) {
  if (!assignDialogVisible.value || !assignTargetPatient.value?.id) return
  const preserveConflictMsg = Boolean(options?.preserveConflictMsg)
  const previousConflictMsg = preserveConflictMsg ? assignConflictMsg.value : ''
  const patientId = assignTargetPatient.value.id
  const sessionSeq = assignSessionSeq
  const requestSeq = ++assignRequestSeq
  assignLoading.value = true
  if (!preserveConflictMsg) {
    assignConflictMsg.value = ''
  }
  try {
    const [summary] = await Promise.all([
      getPatientOwnershipSummary(patientId),
      ensureDoctorCandidates()
    ])
    if (!isActiveAssignRequest(sessionSeq, requestSeq, patientId)) return
    if (!summary || summary.patientId == null || String(summary.patientId) !== String(patientId)) {
      throw new Error('返回的归属概览与当前患者不匹配，请刷新后重试')
    }
    assignSummary.value = summary
    if (summary.currentOwnerRole === 'DOCTOR') {
      const ownerChangedMsg = '该患者当前已归属医生账号，如需更换医生请前往用户管理执行数据交接。'
      assignConflictMsg.value = previousConflictMsg
        ? `${previousConflictMsg}；${ownerChangedMsg}`
        : ownerChangedMsg
    } else if (preserveConflictMsg) {
      const refreshedHint = '（已自动刷新最新概览，请核对后重新提交）'
      assignConflictMsg.value = previousConflictMsg ? `${previousConflictMsg}${refreshedHint}` : ''
    }
  } catch (err) {
    if (!isActiveAssignRequest(sessionSeq, requestSeq, patientId)) return
    // R04：刷新失败必须立即令旧概览失效，避免基于过期数据继续提交
    assignSummary.value = null
    const staleNotice = '概览刷新失败，旧概览已失效，请重新点击「刷新概览」加载最新数据后再提交。'
    assignConflictMsg.value = previousConflictMsg ? `${previousConflictMsg}；${staleNotice}` : staleNotice
    if (err.code !== 401) {
      ElMessage.error(err.message || '刷新归属概览失败')
    }
  } finally {
    if (isActiveAssignRequest(sessionSeq, requestSeq, patientId)) {
      assignLoading.value = false
    }
  }
}

/** 关闭归属纠正弹窗时递增全部序号，立即失效在途概览与提交回调 */
function handleAssignDialogClosed() {
  assignSessionSeq += 1
  assignRequestSeq += 1
  assignSubmitSeq += 1
  assignLoading.value = false
  assignSubmitting.value = false
  assignTargetPatient.value = null
  assignSummary.value = null
  assignConflictMsg.value = ''
  assignForm.targetDoctorId = undefined
  assignForm.reason = '历史归属纠正'
  assignFormRef.value?.clearValidate()
}

/** 提交归属纠正（R03/R04/R05：校验前后复核会话/患者/概览一致性，409 自动刷新保留冲突提示，旧提交按编号区分通知） */
async function handleAssignOwnerSubmit() {
  if (
    assignSubmitting.value ||
    assignLoading.value ||
    !assignDialogVisible.value ||
    !assignFormRef.value ||
    !assignTargetPatient.value?.id ||
    !assignSummary.value
  ) {
    return
  }
  const submitSessionSeq = assignSessionSeq
  const submitPatientId = assignTargetPatient.value.id
  if (
    assignSummary.value.patientId == null ||
    String(assignSummary.value.patientId) !== String(submitPatientId)
  ) {
    ElMessage.warning('患者归属概览与当前选中患者不一致，请刷新概览后重试')
    return
  }

  const valid = await assignFormRef.value.validate().catch(() => false)
  if (!valid) return
  if (
    assignSubmitting.value ||
    assignLoading.value ||
    !isActiveAssignSession(submitSessionSeq, submitPatientId) ||
    !assignSummary.value ||
    assignSummary.value.patientId == null ||
    String(assignSummary.value.patientId) !== String(submitPatientId) ||
    assignHasBlockingIssue.value
  ) {
    return
  }

  const currentSummary = assignSummary.value
  const submitPatientNo = currentSummary.patientNo || assignTargetPatient.value.patientNo || `ID: ${submitPatientId}`
  const submitSeq = ++assignSubmitSeq
  assignSubmitting.value = true
  assignConflictMsg.value = ''
  try {
    const res = await assignPatientOwner(currentSummary.patientId, {
      targetDoctorId: assignForm.targetDoctorId,
      expectedCurrentOwnerId: currentSummary.currentOwnerId,
      expectedActiveRecordCount: Number(currentSummary.sameOwnerActiveRecordCount || 0),
      reason: assignForm.reason
    })
    const isCurrentSession = isActiveAssignSession(submitSessionSeq, submitPatientId)
    if (isCurrentSession) {
      ElMessage.success(
        `归属已纠正至「${res?.targetDoctorName || '目标医生'}」${
          res?.reassignedRecordCount ? `（同步纠正 ${res.reassignedRecordCount} 份病历）` : ''
        }`
      )
      assignDialogVisible.value = false
    } else {
      ElMessage.info(
        `患者「${submitPatientNo}」此前提交的归属纠正已生效（接管医生：${res?.targetDoctorName || '目标医生'}）`
      )
    }
    if (drawerVisible.value && String(currentPatient.value?.id) === String(res?.patientId)) {
      drawerVisible.value = false
    }
    loadData()
  } catch (err) {
    if (err.code === 401) return
    if (err.code === 409) {
      if (isActiveAssignSession(submitSessionSeq, submitPatientId)) {
        const reason = err.message || '患者归属或病历状态已变化'
        assignConflictMsg.value = `本次提交未生效：${reason}`
        await refreshAssignSummary({ preserveConflictMsg: true })
      }
      loadData()
    } else if (isActiveAssignSession(submitSessionSeq, submitPatientId)) {
      ElMessage.error(err.message || '纠正患者归属失败')
    }
  } finally {
    if (submitSeq === assignSubmitSeq) {
      assignSubmitting.value = false
    }
  }
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(
      `确定要删除患者「${row.name}（${row.patientNo}）」吗？此操作不可恢复。`,
      '删除患者确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }

  deletingId.value = row.id
  try {
    await deletePatient(row.id)
    ElMessage.success('删除成功')
    if (tableData.value.length === 1 && query.pageNum > 1) {
      query.pageNum -= 1
    }
    loadData()
  } catch (err) {
    if (err.code === 409) {
      ElMessage.warning(err.message || '该患者存在关联病历，无法删除')
    } else if (err.code !== 401) {
      ElMessage.error(err.message || '删除失败')
    }
  } finally {
    deletingId.value = null
  }
}

async function openHistoryDrawer(row) {
  currentPatient.value = row
  drawerVisible.value = true
  patientRecords.value = []
  recordsLoading.value = true
  try {
    const list = await listPatientRecords(row.id)
    patientRecords.value = list || []
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载历史病历失败')
    }
  } finally {
    recordsLoading.value = false
  }
}

function goEditRecord(id) {
  router.push(`/records/edit/${id}`)
}

function goRecordAnalysis(item) {
  if (item.latestReportId) {
    router.push(`/records/${item.id}/analysis?reportId=${item.latestReportId}`)
  } else {
    router.push(`/records/${item.id}/analysis`)
  }
}

function goCreateRecordForPatient() {
  if (currentPatient.value) {
    router.push({ path: '/records/edit', query: { patientId: currentPatient.value.id } })
  }
}

onMounted(loadData)
</script>

<style scoped>
.search-form :deep(.el-form-item) {
  margin-bottom: 0;
  margin-right: 10px;
}

.allergy-danger {
  color: #cf1322;
  font-weight: 500;
}

.text-muted {
  color: #8c9bad;
}

.masked-tip {
  font-size: 12px;
  color: #8c9bad;
  line-height: 1.4;
  margin-top: 4px;
}

.owner-cell {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.owner-readonly-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.assign-empty-hint {
  margin-top: 4px;
  font-size: 12px;
  color: #d97706;
  line-height: 1.4;
}

.assign-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.patient-summary-box {
  background: #f8fafc;
  border: 1px solid #e8ecf2;
  border-radius: 8px;
  padding: 12px 14px;
  margin-bottom: 14px;
}

.summary-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.summary-name {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}

.summary-no {
  font-size: 12px;
  color: #5c6b7f;
}

.summary-meta {
  font-size: 13px;
  color: #5c6b7f;
  margin: 6px 0 8px;
}

.history-list-wrap {
  min-height: 200px;
}

.history-record-card {
  border: 1px solid #e8ecf2;
  border-radius: 8px;
  padding: 12px 14px;
  margin-bottom: 12px;
  background: #ffffff;
  transition: box-shadow 0.2s ease;
}

.history-record-card:hover {
  box-shadow: 0 2px 10px rgba(22, 119, 255, 0.08);
}

.record-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.record-title {
  font-weight: 600;
  color: #1f2d3d;
  font-size: 14px;
  flex: 1;
  word-break: break-word;
}

.record-tags {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}

.record-card-meta {
  margin-top: 8px;
  font-size: 12px;
  color: #5c6b7f;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}

.record-no-text {
  color: #8c9bad;
}

.record-card-actions {
  margin-top: 10px;
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
