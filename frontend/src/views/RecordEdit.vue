<template>
  <div class="record-edit-page" v-loading="pageLoading">
    <header class="page-head">
      <div class="head-left">
        <button type="button" class="back-link" aria-label="返回" @click="router.push('/records')">
          <el-icon><ArrowLeft /></el-icon>
          <span>返回</span>
        </button>
        <span class="head-sep" aria-hidden="true">/</span>
        <h1 class="head-title">{{ pageTitle }}</h1>
        <status-tag v-if="isEdit" :status="form.status" />
      </div>
      <div class="head-right">
        <el-button text v-if="isEdit" :icon="'Clock'" @click="openVersionDrawer">
          历史版本
        </el-button>
        <el-button type="primary" size="small" class="primary-cta" :loading="saving || postAnalyzing" :disabled="uploading" @click="handleSave">
          <el-icon v-if="!(saving || postAnalyzing)" style="margin-right: 4px"><Check /></el-icon>保存
        </el-button>
      </div>
    </header>

    <div class="page-card">
      <!-- 管理员代录归属提示 / 异常归属拦截提醒（F01 / R02） -->
      <el-alert
        v-if="adminProxyOwnerAlert"
        :type="adminProxyOwnerAlert.type"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
      >
        <template #title>
          <span>{{ adminProxyOwnerAlert.title }}</span>
          <el-button
            v-if="adminProxyOwnerAlert.linkPath"
            link
            type="primary"
            size="small"
            style="margin-left: 8px"
            @click="router.push(adminProxyOwnerAlert.linkPath)"
          >
            {{ adminProxyOwnerAlert.linkText }}
          </el-button>
        </template>
      </el-alert>

      <!-- 患者过敏史安全提示 -->
      <div v-if="allergyAlertText" class="allergy-alert-bar">
        患者过敏史提醒：{{ allergyAlertText }}（病历书写与用药计划请重点规避过敏/不耐受药物）
      </div>

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" hide-required-asterisk class="record-form">
        <el-row :gutter="16">
          <el-col :xs="24" :sm="12" :md="6">
            <el-form-item label="关联患者" prop="patientId">
              <el-select
                v-model="form.patientId"
                filterable
                :disabled="isEdit"
                :loading="patientLoading"
                placeholder="请选择患者（支持搜索姓名/编号）"
                style="width: 100%"
                @change="handlePatientChange"
              >
                <el-option
                  v-for="p in patientOptions"
                  :key="p.id"
                  :label="patientOptionLabel(p)"
                  :value="p.id"
                />
              </el-select>
              <div v-if="isEdit" class="field-tip">编辑模式下不可更换关联患者</div>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12" :md="6">
            <el-form-item label="就诊科室" prop="department">
              <el-select
                v-model="form.department"
                filterable
                allow-create
                default-first-option
                clearable
                placeholder="选择或输入科室"
                style="width: 100%"
              >
                <el-option v-for="dept in departmentOptions" :key="dept" :label="dept" :value="dept" />
              </el-select>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12" :md="6">
            <el-form-item label="就诊类型" prop="visitType">
              <el-select v-model="form.visitType" style="width: 100%">
                <el-option label="门诊 (OUTPATIENT)" value="OUTPATIENT" />
                <el-option label="住院 (INPATIENT)" value="INPATIENT" />
                <el-option label="急诊 (EMERGENCY)" value="EMERGENCY" />
              </el-select>
            </el-form-item>
          </el-col>

          <el-col :xs="24" :sm="12" :md="6">
            <el-form-item label="就诊日期" prop="visitDate">
              <el-date-picker
                v-model="form.visitDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="请选择就诊日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>

          <el-col :span="24">
            <el-form-item label="病历标题" prop="title">
              <el-input
                v-model="form.title"
                maxlength="120"
                show-word-limit
                clearable
                placeholder="请输入病历标题，如：反复胸闷伴胸骨后疼痛3天"
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <div class="section-title-row">
        <span class="section-title">病历原文录入</span>
        <span class="char-count">当前原文 {{ (form.rawContent || '').length }} 字</span>
      </div>

      <!-- 文件上传拖拽区 -->
      <div class="upload-wrapper" v-loading="uploading" element-loading-text="正在解析文件...">
        <el-upload
          drag
          action="#"
          :http-request="handleFileUpload"
          accept=".txt,.pdf,.docx"
          :show-file-list="false"
          :disabled="uploading"
          class="record-uploader"
        >
          <div class="upload-inner">
            <el-icon :size="24" color="#0d827a"><UploadFilled /></el-icon>
            <div class="upload-main-text">
              点击或拖拽文件到此上传，自动提取文本回填下方原文框
            </div>
            <div class="upload-sub-text">支持 .txt / .pdf / .docx（单文件 ≤ 10MB）</div>
          </div>
        </el-upload>
        <div v-if="form.fileName" class="upload-meta-bar">
          <span class="file-name-text">已导入文件：{{ form.fileName }}</span>
        </div>
      </div>

      <el-form ref="rawFormRef" :model="form" :rules="rules" label-position="top" hide-required-asterisk class="record-form">
        <el-form-item label="病历原文内容" prop="rawContent">
          <el-input
            v-model="form.rawContent"
            type="textarea"
            :rows="13"
            class="raw-textarea"
            placeholder="请粘贴完整病历原文，建议包含：主诉、现病史、既往史、过敏史、体格检查、辅助检查、初步诊断与处理计划等段落..."
          />
        </el-form-item>

        <el-form-item v-if="isEdit" label="本次修订说明（选填）" prop="changeNote">
          <el-input
            v-model="form.changeNote"
            maxlength="255"
            show-word-limit
            clearable
            placeholder="填写本次修订说明，如：补充心电图及肌钙蛋白结果"
          />
        </el-form-item>
      </el-form>

      <div class="bottom-action-bar">
        <div class="bottom-buttons">
          <el-button text :disabled="saving || postAnalyzing" @click="router.push('/records')">取消</el-button>
          <el-button type="primary" :loading="saving || postAnalyzing" :disabled="uploading" @click="handleSave">
            {{ isEdit ? '保存病历' : '保存并创建病历' }}
          </el-button>
        </div>
      </div>
    </div>

    <!-- 历史版本抽屉 -->
    <el-drawer v-model="versionDrawerVisible" size="560px" title="病历历史版本">
      <div v-loading="versionLoading" class="version-drawer-content">
        <template v-if="versions.length > 0">
          <div class="timeline-scroll-box">
            <el-timeline>
              <el-timeline-item
                v-for="item in versions"
                :key="item.id"
                :type="isCurrentVersion(item) ? 'primary' : ''"
                :timestamp="fmtTime(item.createdAt)"
              >
                <div
                  class="version-item-card"
                  :class="{ active: activeVersion && activeVersion.id === item.id }"
                  @click="selectVersion(item)"
                >
                  <div class="version-item-head">
                    <div>
                      <strong>v{{ item.versionNo }}</strong>
                      <span v-if="isCurrentVersion(item)"> · 当前版本</span>
                    </div>
                    <span v-if="item.reportId">已有报告</span>
                    <span v-else class="no-report-text">未分析</span>
                  </div>
                  <div class="version-item-note">{{ item.changeNote || '无修订说明' }}</div>
                  <div class="version-item-meta">
                    来源：{{ item.sourceType === 'FILE_UPLOAD' ? '文件上传' : '手动录入' }}
                    <span v-if="item.fileName"> · {{ item.fileName }}</span>
                  </div>
                </div>
              </el-timeline-item>
            </el-timeline>
          </div>

          <div v-if="activeVersion" class="version-detail-box" v-loading="previewLoading">
            <div class="version-detail-head">
              <span>v{{ activeVersion.versionNo }} 原文（{{ (activeVersion.rawContent || '').length }} 字）</span>
              <el-button
                v-if="activeVersion.reportId"
                type="primary"
                size="small"
                text
                @click="goVersionReport(activeVersion)"
              >
                查看该版本分析报告
              </el-button>
            </div>
            <pre class="raw-preview">{{ activeVersion.rawContent || '' }}</pre>
          </div>
        </template>
        <el-empty v-else-if="!versionLoading" description="暂无版本记录" :image-size="90" />
      </div>
    </el-drawer>

    <!-- 版本并发冲突对比弹窗（N01：保留本页未提交输入，展示最新正文供人工合并，禁止自动覆盖） -->
    <el-dialog
      v-model="conflictDialogVisible"
      title="检测到病历版本冲突，已阻止覆盖保存"
      width="860px"
      top="6vh"
      :close-on-click-modal="false"
    >
      <el-alert
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom: 12px"
        :title="conflictMessage"
      />
      <div v-if="conflictLatest" class="conflict-diff-grid">
        <div class="conflict-pane latest">
          <div class="conflict-pane-head">
            <span>服务端最新版本（v{{ conflictLatest.currentVersionNo }}）</span>
            <el-button link type="primary" size="small" @click="copyLatestContent">复制最新正文</el-button>
          </div>
          <div class="conflict-meta">
            标题：{{ conflictLatest.title || '-' }} ｜ 科室：{{ conflictLatest.department || '-' }} ｜ 类型：{{ visitTypeLabels[conflictLatest.visitType] || conflictLatest.visitType }} ｜ 就诊日期：{{ conflictLatest.visitDate || '-' }}
          </div>
          <pre class="conflict-pre">{{ conflictLatest.rawContent || '' }}</pre>
        </div>
        <div class="conflict-pane local">
          <div class="conflict-pane-head">
            <span>本页未提交内容（基于 v{{ form.currentVersionNo || 1 }}）</span>
          </div>
          <div class="conflict-meta">
            标题：{{ form.title || '-' }} ｜ 科室：{{ form.department || '-' }} ｜ 类型：{{ visitTypeLabels[form.visitType] || form.visitType }} ｜ 就诊日期：{{ form.visitDate || '-' }}
          </div>
          <pre class="conflict-pre">{{ form.rawContent || '' }}</pre>
        </div>
      </div>
      <template #footer>
        <el-button @click="conflictDialogVisible = false">关闭并保留本页输入</el-button>
        <el-button type="primary" @click="applyLatestAsBase">载入最新版本作为新基准</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import StatusTag from '../components/StatusTag.vue'
import { getPatient, pagePatients } from '../api/patient'
import {
  createRecord,
  getRecord,
  getVersion,
  listRecordVersions,
  parseRecordFile,
  triggerAnalysis,
  updateRecord
} from '../api/record'
import { useAuthStore } from '../stores/auth'
import { isRepeatAnalysisConflict } from '../utils/analysisConflict'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const departmentOptions = [
  '心血管内科',
  '呼吸内科',
  '消化内科',
  '神经内科',
  '内分泌科',
  '急诊医学科',
  '全科'
]

const recordId = computed(() => (route.params.id ? String(route.params.id) : ''))
const isEdit = computed(() => !!recordId.value)

const pageTitle = computed(() => (isEdit.value ? '编辑病历' : '新建病历'))

const formRef = ref(null)
const rawFormRef = ref(null)
const pageLoading = ref(false)
const patientLoading = ref(false)
const patientOptions = ref([])
const saving = ref(false)
const uploading = ref(false)
const postAnalyzing = ref(false)
const allergyAlertText = ref('')

const adminProxyOwnerAlert = computed(() => {
  if (!authStore.isAdmin || isEdit.value || !form.patientId) {
    return null
  }
  const p = patientOptions.value.find((item) => item.id === form.patientId)
  if (!p) {
    return null
  }
  const ownerLabel = p.creatorName ? `「${p.creatorName}」` : '当前归属账号'
  if (p.creatorRole && p.creatorRole !== 'DOCTOR') {
    return {
      type: 'warning',
      title: `该患者当前归属非医生账号 ${ownerLabel}，无法直接代录病历，请先前往患者管理执行「纠正归属」。`,
      linkPath: '/patients',
      linkText: '前往患者管理'
    }
  }
  if (p.creatorRole === 'DOCTOR' && p.creatorStatus === 0) {
    return {
      type: 'warning',
      title: `该患者归属医生 ${ownerLabel} 已停用，无法代录病历，请先前往用户管理完成数据交接。`,
      linkPath: '/admin/users',
      linkText: '前往用户管理'
    }
  }
  return {
    type: 'info',
    title: `管理员代录模式：新建病历将沿用患者当前归属医生 ${ownerLabel} 作为主管医生，版本作者记录为当前管理员。`,
    linkPath: '',
    linkText: ''
  }
})

const defaultForm = () => ({
  patientId: null,
  department: '',
  visitType: 'OUTPATIENT',
  visitDate: formatToday(),
  title: '',
  rawContent: '',
  sourceType: 'MANUAL',
  fileName: '',
  changeNote: '',
  currentVersionId: null,
  currentVersionNo: 1,
  status: 'DRAFT'
})
const form = reactive(defaultForm())

// 历史版本抽屉状态
const versionDrawerVisible = ref(false)
const versionLoading = ref(false)
const previewLoading = ref(false)
const versions = ref([])
const activeVersion = ref(null)

// 编辑并发冲突对比弹窗状态（N01 / N05）
const conflictDialogVisible = ref(false)
const conflictLatest = ref(null)
const visitTypeLabels = { OUTPATIENT: '门诊', INPATIENT: '住院', EMERGENCY: '急诊' }
const conflictMessage = computed(() => {
  const latest = conflictLatest.value
  if (!latest) return '病历已更新，请核对最新内容。'
  if (latest.currentVersionId === form.currentVersionId) {
    return '病历基础信息已变更，正文版本未变化。本次未保存，请对比两侧信息后再提交。'
  }
  return `正文已从 v${form.currentVersionNo} 更新至 v${latest.currentVersionNo}。本次未保存，请核对最新正文并合并改动。`
})
const baseSnapshot = reactive({
  department: '',
  visitType: 'OUTPATIENT',
  visitDate: '',
  title: ''
})

function captureBaseSnapshot(source) {
  baseSnapshot.department = source?.department || ''
  baseSnapshot.visitType = source?.visitType || 'OUTPATIENT'
  baseSnapshot.visitDate = source?.visitDate || ''
  baseSnapshot.title = source?.title || ''
}

/** 校验非空白原文 */
function validateRawContent(rule, value, callback) {
  if (!value || !String(value).trim()) {
    callback(new Error('病历原文不能为空'))
  } else {
    callback()
  }
}

const rules = {
  patientId: [{ required: true, message: '请选择患者', trigger: 'change' }],
  department: [{ required: true, message: '就诊科室不能为空', trigger: 'change' }],
  visitType: [{ required: true, message: '请选择就诊类型', trigger: 'change' }],
  visitDate: [{ required: true, message: '请选择就诊日期', trigger: 'change' }],
  title: [
    { required: true, message: '病历标题不能为空', trigger: 'blur' },
    { max: 120, message: '病历标题不能超过120个字符', trigger: 'blur' }
  ],
  rawContent: [{ required: true, validator: validateRawContent, trigger: 'blur' }]
}

function formatToday() {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function fmtTime(value) {
  return value ? String(value).replace('T', ' ') : ''
}

function patientOptionLabel(p) {
  return p.patientNo ? `${p.name}（${p.patientNo}）` : `${p.name}`
}

function isCurrentVersion(item) {
  if (form.currentVersionId && (item.versionId || item.id)) {
    return (item.versionId || item.id) === form.currentVersionId
  }
  return item.versionNo === form.currentVersionNo
}

/** 加载当前医生可见的患者下拉选项 */
async function loadPatients() {
  patientLoading.value = true
  try {
    const data = await pagePatients({ pageNum: 1, pageSize: 100 })
    patientOptions.value = (data && data.list) || []
  } catch (err) {
    if (err.code !== 401) {
      patientOptions.value = []
    }
  } finally {
    patientLoading.value = false
  }
}

/** 若指定患者不在下拉前100条内，尝试查询补充进选项 */
async function ensurePatientOption(pid) {
  if (!pid) return
  if (patientOptions.value.some((p) => p.id === pid)) return
  try {
    const detail = await getPatient(pid)
    patientOptions.value.unshift({
      id: detail.id,
      name: detail.name,
      patientNo: detail.patientNo,
      allergyHistory: detail.allergyHistory,
      creatorId: detail.creatorId,
      creatorName: detail.creatorName,
      creatorRole: detail.creatorRole,
      creatorStatus: detail.creatorStatus
    })
  } catch {
    patientOptions.value.unshift({ id: pid, name: `患者 #${pid}`, patientNo: '' })
  }
}

function syncAllergyAlert() {
  const p = patientOptions.value.find((item) => item.id === form.patientId)
  const allergy = p ? p.allergyHistory : null
  if (allergy && !String(allergy).startsWith('无明确')) {
    allergyAlertText.value = allergy
  } else {
    allergyAlertText.value = ''
  }
}

function handlePatientChange() {
  syncAllergyAlert()
  // 若标题为空，自动生成默认病历标题建议
  if (!form.title || !form.title.trim()) {
    const p = patientOptions.value.find((item) => item.id === form.patientId)
    if (p && p.name) {
      const typeText =
        form.visitType === 'INPATIENT' ? '住院病历' : form.visitType === 'EMERGENCY' ? '急诊病历' : '门诊病历'
      form.title = `${p.name}的${typeText}`
    }
  }
}

/** 初始化页面（新建或编辑回显） */
async function initPage() {
  Object.assign(form, defaultForm())
  form.department = authStore.userInfo?.role === 'DOCTOR' ? authStore.userInfo.department || '' : ''
  allergyAlertText.value = ''
  versions.value = []
  activeVersion.value = null

  await loadPatients()

  if (isEdit.value) {
    pageLoading.value = true
    try {
      const detail = await getRecord(recordId.value)
      form.patientId = detail.patientId
      form.department = detail.department || ''
      form.visitType = detail.visitType || 'OUTPATIENT'
      form.visitDate = detail.visitDate || formatToday()
      form.title = detail.title || ''
      form.rawContent = detail.rawContent || ''
      form.sourceType = detail.sourceType || 'MANUAL'
      form.fileName = detail.fileName || ''
      form.changeNote = ''
      form.currentVersionId = detail.currentVersionId || null
      form.currentVersionNo = detail.currentVersionNo || 1
      form.status = detail.status || 'DRAFT'
      captureBaseSnapshot(detail)
      await ensurePatientOption(form.patientId)
      if (detail.allergyHistory && !String(detail.allergyHistory).startsWith('无明确')) {
        allergyAlertText.value = detail.allergyHistory
      } else {
        syncAllergyAlert()
      }
      formRef.value?.clearValidate()
      rawFormRef.value?.clearValidate()
    } catch (err) {
      if (err.code !== 401) {
        ElMessage.error(err.message || '加载病历详情失败')
      }
      if (err.code === 403 || err.code === 404) {
        router.replace('/records')
      }
    } finally {
      pageLoading.value = false
    }
  } else if (route.query.patientId) {
    const pid = Number(route.query.patientId)
    if (!Number.isNaN(pid) && pid > 0) {
      await ensurePatientOption(pid)
      form.patientId = pid
      handlePatientChange()
    }
  }
}

watch(() => route.params.id, () => {
  initPage()
})

/** 自定义上传解析逻辑 */
async function handleFileUpload(options) {
  const file = options.file
  if (!file || uploading.value) return

  const name = file.name || ''
  if (!/\.(txt|pdf|docx)$/i.test(name)) {
    ElMessage.warning('仅支持 .txt、.pdf、.docx 格式的病历文件')
    return
  }
  if (file.size > 10 * 1024 * 1024) {
    ElMessage.warning('文件大小不能超过 10MB')
    return
  }

  uploading.value = true
  try {
    const formData = new FormData()
    formData.append('file', file)
    const data = await parseRecordFile(formData)
    form.rawContent = data.extractedText || ''
    form.sourceType = 'FILE_UPLOAD'
    form.fileName = data.fileName || name
    rawFormRef.value?.clearValidate('rawContent')
    ElMessage.success('解析成功，已自动填充病历原文')
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.warning(err.message || '文件解析失败，请手动粘贴文本')
    }
  } finally {
    uploading.value = false
  }
}

/** 弹窗询问是否立即发起 DeepSeek 智能分析 */
async function askImmediateAnalysis() {
  try {
    await ElMessageBox.confirm('是否立即发起 DeepSeek 智能分析？', '保存成功', {
      confirmButtonText: '立即分析',
      cancelButtonText: '稍后手动分析',
      type: 'success',
      closeOnClickModal: false
    })
    return true
  } catch {
    return false
  }
}

/**
 * 调用智能分析并跳转分析页；支持 409 二次确认重跑。
 * @returns {Promise<boolean>} 是否已完成跳转（true 表示已跳转，false 表示未跳转由调用方处理后续导航）
 */
async function runAnalysisAndNavigate(targetRecordId, versionId) {
  if (!versionId) return false
  postAnalyzing.value = true
  try {
    const anaRes = await triggerAnalysis(versionId, false)
    ElMessage.success('智能分析完成')
    if (anaRes && anaRes.reportId) {
      router.push(`/records/${targetRecordId}/analysis?reportId=${anaRes.reportId}`)
    } else {
      router.push(`/records/${targetRecordId}/analysis`)
    }
    return true
  } catch (err) {
    if (isRepeatAnalysisConflict(err)) {
      try {
        await ElMessageBox.confirm(err.message || '该版本已存在分析报告，是否确认重新分析？', '重复分析确认', {
          confirmButtonText: '确认重新分析',
          cancelButtonText: '取消',
          type: 'warning'
        })
      } catch {
        return false
      }
      // 用户确认重新分析
      try {
        const anaRes = await triggerAnalysis(versionId, true)
        ElMessage.success('智能分析完成')
        if (anaRes && anaRes.reportId) {
          router.push(`/records/${targetRecordId}/analysis?reportId=${anaRes.reportId}`)
        } else {
          router.push(`/records/${targetRecordId}/analysis`)
        }
        return true
      } catch (retryErr) {
        if (retryErr.code !== 401) {
          ElMessage.error(retryErr.message || '重新分析失败，可在分析页手动重试')
        }
        router.push(`/records/${targetRecordId}/analysis`)
        return true
      }
    }
    if (err.code !== 401) {
      ElMessage.error(err.message || '发起分析失败，可在分析页手动重试')
    }
    // 跳转分析页展示具体失败状态并提供重试入口
    router.push(`/records/${targetRecordId}/analysis`)
    return true
  } finally {
    postAnalyzing.value = false
  }
}

/** 保存病历（先校验表单，区分新建与修改两种响应） */
async function handleSave() {
  if (saving.value || postAnalyzing.value) return
  if (uploading.value) {
    ElMessage.warning('文件正在解析中，请稍候再保存')
    return
  }

  const valid = await formRef.value.validate().catch(() => false)
  const rawValid = await rawFormRef.value.validate().catch(() => false)
  if (!valid || !rawValid) return

  saving.value = true
  try {
    if (!isEdit.value) {
      // 新建病历
      const payload = {
        patientId: form.patientId,
        department: form.department.trim(),
        visitType: form.visitType || 'OUTPATIENT',
        visitDate: form.visitDate,
        title: form.title.trim(),
        rawContent: form.rawContent,
        sourceType: form.sourceType || 'MANUAL',
        fileName: form.fileName || null
      }
      const res = await createRecord(payload)
      ElMessage.success('病历创建成功（v1）')
      saving.value = false

      const goNow = await askImmediateAnalysis()
      if (goNow) {
        const navigated = await runAnalysisAndNavigate(res.recordId, res.versionId)
        if (navigated) return
      }
      router.push(`/records/edit/${res.recordId}`)
    } else {
      // 编辑病历：显式携带打开时的基准版本 ID 与基础信息快照，防止旧页面静默覆盖最新正文或元数据（N01 / N04 / N05）
      const payload = {
        department: form.department.trim(),
        visitType: form.visitType || 'OUTPATIENT',
        visitDate: form.visitDate,
        title: form.title.trim(),
        rawContent: form.rawContent,
        sourceType: form.sourceType || 'MANUAL',
        fileName: form.fileName || null,
        changeNote: form.changeNote ? form.changeNote.trim() : '',
        expectedVersionId: form.currentVersionId,
        expectedDepartment: baseSnapshot.department,
        expectedVisitType: baseSnapshot.visitType,
        expectedVisitDate: baseSnapshot.visitDate || null,
        expectedTitle: baseSnapshot.title
      }
      const res = await updateRecord(recordId.value, payload)
      form.currentVersionId = res.versionId || form.currentVersionId
      form.currentVersionNo = res.versionNo || form.currentVersionNo
      form.status = res.status || form.status
      form.changeNote = ''
      captureBaseSnapshot(payload)
      if (res.versionCreated) {
        ElMessage.success(`已生成新版本 v${res.versionNo}，病历状态已重置为待分析`)
      } else {
        ElMessage.success('资料已更新（原文未变化，未生成冗余版本）')
      }
      saving.value = false

      const goNow = await askImmediateAnalysis()
      if (goNow) {
        const navigated = await runAnalysisAndNavigate(res.recordId || Number(recordId.value), res.versionId)
        if (navigated) return
      }
      router.push('/records')
    }
  } catch (err) {
    if (isEdit.value && err.code === 409 && /其他页面|最新版本|版本已变更|基础信息已变更/.test(err.message || '')) {
      ElMessage.warning(err.message || '检测到病历版本冲突，请先对比最新正文')
      await openConflictCompareDialog()
    } else if (err.code !== 401) {
      ElMessage.error(err.message || '保存病历失败，请稍后重试')
    }
  } finally {
    saving.value = false
  }
}

/** 发生版本冲突时拉取服务端最新详情并展示对比弹窗，保留本页未提交内容不覆盖。 */
async function openConflictCompareDialog() {
  try {
    conflictLatest.value = await getRecord(recordId.value)
    conflictDialogVisible.value = true
  } catch (loadErr) {
    if (loadErr.code !== 401) {
      ElMessage.error(loadErr.message || '获取最新版本失败，请先手动备份本页内容后再刷新页面')
    }
  }
}

async function copyLatestContent() {
  const text = conflictLatest.value?.rawContent || ''
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制服务端最新正文')
  } catch {
    ElMessage.info('请直接选中左侧最新正文区域复制')
  }
}

async function applyLatestAsBase() {
  if (!conflictLatest.value) return
  try {
    await ElMessageBox.confirm(
      `确认用服务端最新版本 v${conflictLatest.value.currentVersionNo} 替换本页当前编辑内容吗？本页未提交的改动将被清空（建议先复制合并）。`,
      '载入最新版本确认',
      { type: 'warning', confirmButtonText: '确认载入最新版本', cancelButtonText: '保留本页内容' }
    )
  } catch {
    return
  }
  const latest = conflictLatest.value
  form.department = latest.department || form.department
  form.visitType = latest.visitType || form.visitType
  form.visitDate = latest.visitDate || form.visitDate
  form.title = latest.title || form.title
  form.rawContent = latest.rawContent || ''
  form.sourceType = latest.sourceType || 'MANUAL'
  form.fileName = latest.fileName || ''
  form.changeNote = ''
  form.currentVersionId = latest.currentVersionId || null
  form.currentVersionNo = latest.currentVersionNo || 1
  form.status = latest.status || 'DRAFT'
  captureBaseSnapshot(latest)
  conflictDialogVisible.value = false
  formRef.value?.clearValidate()
  rawFormRef.value?.clearValidate()
  ElMessage.success(`已载入最新版本 v${form.currentVersionNo}，可在其基础上合并并保存`)
}

/** 打开历史版本抽屉 */
async function openVersionDrawer() {
  if (!isEdit.value) return
  versionDrawerVisible.value = true
  versionLoading.value = true
  versions.value = []
  activeVersion.value = null
  try {
    const list = await listRecordVersions(recordId.value)
    versions.value = list || []
    const current = versions.value.find((v) => isCurrentVersion(v)) || versions.value[0] || null
    if (current) {
      await selectVersion(current)
    }
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载历史版本失败')
    }
  } finally {
    versionLoading.value = false
  }
}

/** 选中某版本预览原文（列表已带 rawContent 直接用，否则调 getVersion 获取） */
async function selectVersion(item) {
  activeVersion.value = { ...item }
  if (item.rawContent != null) return

  previewLoading.value = true
  try {
    const full = await getVersion(item.versionId || item.id)
    if (activeVersion.value && activeVersion.value.id === item.id) {
      activeVersion.value = { ...activeVersion.value, ...full }
    }
  } catch (err) {
    if (err.code !== 401) {
      ElMessage.error(err.message || '加载版本原文失败')
    }
  } finally {
    previewLoading.value = false
  }
}

function goVersionReport(item) {
  if (!item.reportId) return
  router.push(`/records/${recordId.value}/analysis?reportId=${item.reportId}`)
}

onMounted(() => {
  initPage()
})
</script>

<style scoped>
.record-edit-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-height: 36px;
}

.head-left,
.head-right {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.back-link {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-family: inherit;
  font-size: var(--font-sm, 13px);
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 6px 4px 0;
  border-radius: 6px;
  cursor: pointer;
  flex-shrink: 0;
  transition: color 0.15s ease, background-color 0.15s ease;
}

.back-link:hover {
  color: var(--text-main, #10242d);
  background: #ededed;
}

.head-sep {
  color: #c5d1d2;
  flex-shrink: 0;
}

.head-title {
  margin: 0;
  font-size: var(--font-md, 16px);
  font-weight: 600;
  color: var(--text-main, #10242d);
  white-space: nowrap;
}

.primary-cta {
  height: 30px;
  padding: 0 14px;
}

.allergy-alert-bar {
  background-color: transparent;
  border: none;
  color: #b83b3b;
  border-radius: 6px;
  padding: 6px 0;
  font-size: var(--font-sm);
  margin-bottom: 14px;
}

.field-tip {
  font-size: var(--font-xs);
  color: #8c9bad;
  margin-top: 4px;
  line-height: 1.4;
}

.record-form :deep(.el-form-item) {
  margin-bottom: 14px;
}

.record-form :deep(.el-form-item__label) {
  font-family: var(--font-sans);
  font-size: var(--font-sm);
  font-weight: 500;
  color: var(--text-secondary);
}

.record-form :deep(.el-date-editor.el-input),
.record-form :deep(.el-date-editor.el-input__wrapper) {
  width: 100%;
}

.section-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 4px 0 10px;
}

.section-title {
  font-size: var(--font-base);
  font-weight: 600;
  color: var(--text-main);
}

.char-count {
  font-size: var(--font-sm);
  color: var(--primary-color);
  font-weight: 500;
}

.upload-wrapper {
  border-radius: 8px;
  margin-bottom: 14px;
}

.record-uploader :deep(.el-upload) {
  width: 100%;
}

.record-uploader :deep(.el-upload-dragger) {
  width: 100%;
  background: #f5f7f7;
  border: none;
  padding: 12px 16px;
  transition: background-color 0.2s ease;
}

.record-uploader :deep(.el-upload-dragger:hover) {
  background: #edf1f0;
}

.upload-inner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.upload-main-text {
  font-size: var(--font-base);
  color: #0b6d67;
  font-weight: 500;
}

.upload-sub-text {
  font-size: var(--font-xs);
  color: #5c6b7f;
}

.upload-meta-bar {
  display: flex;
  align-items: center;
  margin-top: 8px;
  font-size: var(--font-xs);
  color: var(--text-secondary);
}

.file-name-text {
  color: var(--text-main);
}

.record-form :deep(.el-input__inner),
.raw-textarea :deep(textarea) {
  font-family: var(--font-sans);
  font-size: var(--font-base);
}

.raw-textarea :deep(textarea) {
  line-height: 1.75;
  color: var(--text-main);
}

.bottom-action-bar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  padding-top: 4px;
}

.bottom-buttons {
  display: flex;
  align-items: center;
  gap: 10px;
}

.timeline-scroll-box {
  max-height: 42vh;
  overflow-y: auto;
  padding-right: 6px;
}

.version-item-card {
  border-radius: 8px;
  padding: 10px 12px;
  cursor: pointer;
  background: #ffffff;
  transition: all 0.2s ease;
}

.version-item-card:hover {
  background: #f6f8f8;
}

.version-item-card.active {
  background: #edf3f2;
}

.version-item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.version-item-note {
  font-size: var(--font-sm);
  color: #1f2d3d;
  margin: 6px 0 4px;
}

.version-item-meta,
.no-report-text {
  font-size: var(--font-xs);
  color: #8c9bad;
}

.version-detail-box {
  margin-top: 12px;
  border-top: 1px solid var(--border-color);
  padding-top: 12px;
}

.version-detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: var(--font-sm);
  font-weight: 600;
  color: #1f2d3d;
}

.raw-preview {
  background: #f8fafc;
  border-radius: 8px;
  padding: 12px;
  margin: 0;
  max-height: 40vh;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: var(--font-mono);
  font-size: var(--font-xs);
  line-height: 1.65;
  color: #1f2d3d;
}

.conflict-diff-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}

.conflict-pane {
  border-radius: 8px;
  padding: 10px 12px;
  background: #fafbfc;
  min-width: 0;
}

.conflict-pane.latest {
  background: #f0f7ff;
}

.conflict-pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: var(--font-sm);
  font-weight: 600;
  color: #1f2d3d;
  margin-bottom: 6px;
}

.conflict-meta {
  font-size: var(--font-xs);
  color: #5c6b7f;
  margin-bottom: 8px;
  line-height: 1.5;
}

.conflict-pre {
  margin: 0;
  max-height: 320px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  background: #ffffff;
  border-radius: 6px;
  padding: 10px;
  font-family: var(--font-mono);
  font-size: var(--font-xs);
  line-height: 1.6;
  color: #1f2d3d;
}

@media (max-width: 768px) {
  .conflict-diff-grid {
    grid-template-columns: 1fr;
  }
}
</style>
