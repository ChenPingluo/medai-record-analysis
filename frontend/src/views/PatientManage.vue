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
        <el-table-column label="病历数" width="85" align="center">
          <template #default="{ row }">{{ row.recordCount || 0 }} 份</template>
        </el-table-column>
        <el-table-column label="操作" width="225" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openHistoryDrawer(row)">历史病历</el-button>
            <el-button link type="primary" size="small" @click="openEditDialog(row)">编辑</el-button>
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
          <el-button type="primary" size="small" @click="goCreateRecordForPatient">为该患者新建病历</el-button>
        </el-empty>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'
import {
  createPatient,
  deletePatient,
  getPatient,
  listPatientRecords,
  pagePatients,
  updatePatient
} from '../api/patient'

const router = useRouter()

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
  name: '',
  gender: 'UNKNOWN',
  age: 0,
  phone: '',
  idCard: '',
  allergyHistory: '无明确过敏史',
  pastHistory: ''
})
const form = reactive(initialForm())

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

const rules = {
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
  dialogVisible.value = true
  resetFormFields()
}

async function openEditDialog(row) {
  dialogMode.value = 'edit'
  editingId.value = row.id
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
