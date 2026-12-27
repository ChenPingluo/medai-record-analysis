<template>
  <div class="record-review-page" v-loading="loading">
    <!-- 顶部常驻免责声明 -->
    <disclaimer-banner />

    <!-- 加载失败空态 -->
    <el-result
      v-if="loadError && !report"
      icon="error"
      title="无法加载复核报告"
      :sub-title="loadError"
    >
      <template #extra>
        <el-button type="primary" @click="loadAll">重新加载</el-button>
        <el-button @click="router.push('/reports')">返回历史报告</el-button>
      </template>
    </el-result>

    <template v-if="report">
      <!-- 顶部工具条卡 -->
      <div class="toolbar-card">
        <div class="toolbar-left">
          <el-button @click="goBack">
            <el-icon class="el-icon--left"><ArrowLeft /></el-icon>返回
          </el-button>
          <div class="title-block">
            <div class="main-title">
              {{ report.recordTitle || '未命名病历' }}
              <el-tag size="small" type="info" effect="plain" class="version-tag">v{{ report.versionNo || 1 }}</el-tag>
            </div>
            <div class="sub-title">
              病历号：{{ report.recordNo || '-' }}
              <span class="sep">|</span>
              病历 ID：{{ report.recordId }}
              <span class="sep">|</span>
              报告 ID：{{ report.reportId }}
            </div>
          </div>
          <div class="tag-group">
            <el-tag :type="report.source === 'MOCK' ? 'warning' : 'success'" size="small" effect="light">
              {{ report.source === 'MOCK' ? 'Mock 演示' : 'DeepSeek 实时' }}
            </el-tag>
            <risk-tag :level="report.riskLevel" />
            <status-tag :status="report.status" />
          </div>
        </div>
        <div class="toolbar-right">
          <el-button type="primary" plain @click="goAnalysisPage">查看完整分析报告</el-button>
        </div>
      </div>

      <!-- 左右分栏（46% : 54%，各自独立滚动） -->
      <div class="review-split">
        <!-- 左栏：病历原文对照 -->
        <div class="review-left">
          <div class="patient-bar">
            <div class="patient-main">
              <strong class="patient-name">{{ report.patient?.name || '未知患者' }}</strong>
              <span class="patient-meta">{{ genderText(report.patient?.gender) }}</span>
              <span class="patient-meta">{{ report.patient?.age != null ? report.patient.age + ' 岁' : '-' }}</span>
            </div>
            <el-tag
              :type="hasAllergyAlert ? 'danger' : 'info'"
              size="small"
              effect="light"
              class="allergy-tag"
            >
              过敏史：{{ report.patient?.allergyHistory || '未记录' }}
            </el-tag>
          </div>

          <!-- AI 结论折叠对照块 -->
          <el-collapse class="ai-summary-collapse">
            <el-collapse-item title="AI 病情摘要与疑似诊断参考（点击展开对照）" name="aiSummary">
              <div class="ai-summary-body">
                <div class="ai-block-label">风险判定依据</div>
                <p class="ai-text">{{ report.riskReason || '暂无' }}</p>
                <div class="ai-block-label">病情摘要</div>
                <p class="ai-text">{{ report.summary || '暂无摘要' }}</p>
                <div class="ai-block-label">疑似诊断参考</div>
                <div v-if="diagnosesList.length" class="diag-chips">
                  <el-tag
                    v-for="(d, idx) in diagnosesList"
                    :key="idx"
                    size="small"
                    :type="d.confidence === 'HIGH' ? 'danger' : 'warning'"
                    effect="plain"
                  >
                    {{ d.name }}
                  </el-tag>
                </div>
                <div v-else class="ai-text">暂无诊断数据</div>
              </div>
            </el-collapse-item>
          </el-collapse>

          <div class="raw-section-header">
            <span class="section-title">病历原文对照（{{ rawLength }} 字）</span>
            <el-button v-if="activeQcKey" link type="primary" size="small" @click="activeQcKey = ''">
              取消高亮聚焦
            </el-button>
          </div>
          <div ref="rawBoxRef" class="raw-text-box">
            <template v-for="(seg, idx) in highlightSegments" :key="idx">
              <mark
                v-if="seg.isMark"
                :data-evidence-id="seg.evidenceKey"
                class="evidence-mark"
                :class="{ active: seg.active }"
              >{{ seg.text }}</mark>
              <span v-else>{{ seg.text }}</span>
            </template>
          </div>
        </div>

        <!-- 右栏：质控问题清单 + 人工修正区 + 复核归档区 -->
        <div class="review-right">
          <!-- 1. 质控问题清单 -->
          <qc-panel
            ref="qcPanelRef"
            :issues="qcIssues"
            :score="report.qcSummaryScore ?? 100"
            :readonly="isReadonly"
            @handled="refreshAfterHandle"
            @locate="locateIssue"
          />

          <!-- 2. 人工修正区 -->
          <div class="section-card">
            <el-collapse v-model="revisedCollapse" class="borderless-collapse">
              <el-collapse-item name="revised">
                <template #title>
                  <span class="section-card-title">✍ 医生人工修正（选填，不覆盖 AI 原结论）</span>
                </template>
                <el-alert
                  type="info"
                  :closable="false"
                  show-icon
                  title="人工修正内容将单独保存至修正记录，AI 原始结论保留不覆盖。"
                  class="revise-tip"
                />
                <el-form label-position="top" size="default">
                  <el-form-item label="修正后最终诊断">
                    <el-input
                      v-model="revisedForm.finalDiagnosis"
                      type="textarea"
                      :rows="2"
                      maxlength="300"
                      show-word-limit
                      :disabled="isReadonly"
                      placeholder="如：急性前壁ST段抬高型心肌梗死（请结合临床核实）"
                    />
                    <div class="field-extra">
                      <el-button
                        v-if="diagnosesList.length && !isReadonly"
                        link
                        type="primary"
                        size="small"
                        @click="fillAiDiagnosis"
                      >
                        填入 AI 首选诊断：{{ diagnosesList[0].name }}
                      </el-button>
                    </div>
                  </el-form-item>
                  <el-form-item label="调整风险等级">
                    <el-select
                      v-model="revisedForm.riskLevelOverride"
                      clearable
                      :disabled="isReadonly"
                      placeholder="不调整（保留 AI 风险等级，仅在此记录参考）"
                      style="width: 100%"
                    >
                      <el-option label="高风险 (HIGH)" value="HIGH" />
                      <el-option label="中风险 (MEDIUM)" value="MEDIUM" />
                      <el-option label="低风险 (LOW)" value="LOW" />
                    </el-select>
                  </el-form-item>
                  <el-form-item label="补充临床备注">
                    <el-input
                      v-model="revisedForm.clinicalNotes"
                      type="textarea"
                      :rows="3"
                      maxlength="1000"
                      show-word-limit
                      :disabled="isReadonly"
                      placeholder="如：严禁使用阿司匹林与青霉素类药物，注意消化道出血风险。"
                    />
                  </el-form-item>
                </el-form>
              </el-collapse-item>
            </el-collapse>
          </div>

          <!-- 3. 复核归档提交区 -->
          <div class="section-card archive-card">
            <div class="section-card-title archive-title">复核归档提交</div>

            <div v-if="report.reviewedByName || report.reviewedAt" class="reviewed-info-bar">
              最近复核人：{{ report.reviewedByName || '-' }} · 复核时间：{{ formatTime(report.reviewedAt) }}
            </div>

            <div class="comment-label">
              医生复核意见 <span class="required-star">*</span>
            </div>
            <el-input
              ref="commentInputRef"
              v-model="doctorComment"
              type="textarea"
              :rows="3"
              maxlength="2000"
              show-word-limit
              :disabled="isReadonly"
              placeholder="如：同意AI关于急性心梗的高危评估，已调整抗血小板用药并启动绿色通道。"
              @blur="doctorCommentTouched = true"
            />
            <div
              v-if="doctorCommentTouched && !doctorComment.trim()"
              class="comment-error-tip"
            >
              请填写医生复核意见后再归档
            </div>

            <!-- 未处理 HIGH 缺陷常驻红色警示 -->
            <el-alert
              v-if="!isReadonly && openHighCount > 0"
              type="error"
              :closable="false"
              show-icon
              class="open-high-alert"
              :title="'⚠ 尚有 ' + openHighCount + ' 项未处理的严重(HIGH)质控缺陷，请先在上方逐条处置（确认/已修订/忽略）后再归档。'"
            />
            <el-alert
              v-else-if="!isReadonly && report.status === 'PENDING_REVIEW'"
              type="success"
              :closable="false"
              show-icon
              class="open-high-alert"
              title="严重质控缺陷均已处置或无严重缺陷，填写复核意见后可提交归档。"
            />

            <el-button
              type="primary"
              size="large"
              class="submit-review-btn"
              :loading="submitting"
              :disabled="isReadonly"
              @click="handleArchive"
            >
              {{ submitButtonLabel }}
            </el-button>
            <div v-if="readonlyTip" class="superseded-tip">
              {{ readonlyTip }}
            </div>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getReportDetail, listQcIssues, submitReview } from '../api/review'
import { getRecordDetail } from '../api/analysis'
import { splitHighlightSegments } from '../utils/highlight'
import QcPanel from '../components/QcPanel.vue'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'
import DisclaimerBanner from '../components/DisclaimerBanner.vue'

const route = useRoute()
const router = useRouter()

const reportId = computed(() => route.params.reportId)
const loading = ref(false)
const submitting = ref(false)
const report = ref(null)
const recordDetail = ref(null)
const qcIssues = ref([])
const loadError = ref('')

const doctorComment = ref('')
const doctorCommentTouched = ref(false)
const commentInputRef = ref(null)

const revisedForm = reactive({
  finalDiagnosis: '',
  riskLevelOverride: '',
  clinicalNotes: ''
})
const revisedCollapse = ref(['revised'])

const activeQcKey = ref('')
const rawBoxRef = ref(null)
const qcPanelRef = ref(null)

const diagnosesList = computed(() => (Array.isArray(report.value?.diagnoses) ? report.value.diagnoses : []))
const rawLength = computed(() => (report.value?.rawContent || '').length)
const isSuperseded = computed(() => report.value?.status === 'SUPERSEDED')
const isArchived = computed(() => report.value?.status === 'REVIEWED')
const isVersionMismatch = computed(() => {
  if (!report.value || report.value.status !== 'PENDING_REVIEW' || !recordDetail.value) return false
  return (
    Number(report.value.versionId) !== Number(recordDetail.value.currentVersionId) ||
    Number(report.value.reportId) !== Number(recordDetail.value.latestReportId) ||
    recordDetail.value.status !== 'PENDING_REVIEW'
  )
})
const isReadonly = computed(() => isSuperseded.value || isArchived.value || isVersionMismatch.value)

const submitButtonLabel = computed(() => {
  if (isSuperseded.value) return '已被新版本替代（只读）'
  if (isArchived.value) return '已完成复核归档（只读）'
  if (isVersionMismatch.value) return '历史版本/非当前报告（只读）'
  return '确认复核归档'
})

const readonlyTip = computed(() => {
  if (isSuperseded.value) return '该报告已被新版本替代，不可再复核归档或处置质控项，请前往最新报告。'
  if (isArchived.value) return '该报告已完成复核归档（只读），历史复核结论永久保留不可重复覆盖。'
  if (isVersionMismatch.value) return '该报告对应历史病历版本或已非当前有效报告（只读），请前往最新报告进行复核。'
  return ''
})

const hasAllergyAlert = computed(() => {
  const allergy = report.value?.patient?.allergyHistory || ''
  return allergy.trim() !== '' && !allergy.includes('无明确') && !allergy.includes('否认')
})

const openHighCount = computed(
  () => qcIssues.value.filter((i) => i.severity === 'HIGH' && i.handleStatus === 'OPEN').length
)

const qcRanges = computed(() =>
  qcIssues.value
    .filter(
      (q) =>
        q.startOffset !== null &&
        q.startOffset !== undefined &&
        q.endOffset !== null &&
        q.endOffset !== undefined &&
        q.startOffset >= 0 &&
        q.endOffset > q.startOffset
    )
    .map((q) => ({
      startOffset: q.startOffset,
      endOffset: q.endOffset,
      evidenceKey: 'qc-' + q.id,
      active: activeQcKey.value === 'qc-' + q.id
    }))
)

const highlightSegments = computed(() =>
  splitHighlightSegments(report.value?.rawContent || '', qcRanges.value)
)

onMounted(() => {
  loadAll()
})

async function loadAll() {
  if (!reportId.value) return
  loading.value = true
  loadError.value = ''
  try {
    const detail = await getReportDetail(reportId.value)
    report.value = detail || {}
    if (detail?.recordId) {
      try {
        recordDetail.value = await getRecordDetail(detail.recordId)
      } catch (e) {
        recordDetail.value = null
      }
    } else {
      recordDetail.value = null
    }
    try {
      qcIssues.value = await listQcIssues(reportId.value)
    } catch (e) {
      qcIssues.value = Array.isArray(detail?.qcIssues) ? detail.qcIssues : []
    }
    applyServerFormValues(detail)
  } catch (err) {
    report.value = null
    loadError.value = (err && err.message) || '加载报告详情失败'
  } finally {
    loading.value = false
  }
}

/** 将服务端复核数据回显到本地表单（仅在初次加载或归档成功后调用，避免覆盖医生正在输入的内容） */
function applyServerFormValues(detail) {
  doctorComment.value = detail?.doctorComment || ''
  doctorCommentTouched.value = false
  let rs = detail?.revisedStructured
  if (typeof rs === 'string') {
    try {
      rs = JSON.parse(rs)
    } catch (e) {
      rs = null
    }
  }
  if (rs && typeof rs === 'object') {
    revisedForm.finalDiagnosis = rs.finalDiagnosis != null ? String(rs.finalDiagnosis) : ''
    revisedForm.riskLevelOverride = ['LOW', 'MEDIUM', 'HIGH'].includes(rs.riskLevelOverride)
      ? rs.riskLevelOverride
      : ''
    revisedForm.clinicalNotes = rs.clinicalNotes != null ? String(rs.clinicalNotes) : ''
  } else {
    revisedForm.finalDiagnosis = ''
    revisedForm.riskLevelOverride = ''
    revisedForm.clinicalNotes = ''
  }
}

/** 处置质控项后仅刷新报告详情与质控列表，不覆盖本地未提交的医生意见/修正输入 */
async function refreshAfterHandle() {
  try {
    const detail = await getReportDetail(reportId.value)
    if (detail) {
      report.value = detail
    }
  } catch (e) {
    // 报告详情刷新失败不影响质控列表刷新
  }
  try {
    qcIssues.value = await listQcIssues(reportId.value)
  } catch (e) {
    // 全局拦截器已提示
  }
}

async function locateIssue(issue) {
  const rawLen = (report.value?.rawContent || '').length
  if (
    !issue ||
    issue.startOffset === null ||
    issue.startOffset === undefined ||
    issue.startOffset < 0 ||
    issue.endOffset === null ||
    issue.endOffset === undefined ||
    issue.endOffset <= issue.startOffset ||
    issue.endOffset > rawLen
  ) {
    ElMessage.info('该质控项为缺项提醒，无对应原文位置')
    return
  }
  activeQcKey.value = 'qc-' + issue.id
  await nextTick()
  const box = rawBoxRef.value
  if (box) {
    const target =
      box.querySelector(`[data-evidence-id="${activeQcKey.value}"]`) ||
      box.querySelector('.evidence-mark.active')
    if (target) {
      target.scrollIntoView({ behavior: 'smooth', block: 'center' })
    }
  }
}

function fillAiDiagnosis() {
  if (diagnosesList.value.length && diagnosesList.value[0].name) {
    revisedForm.finalDiagnosis = diagnosesList.value[0].name
    ElMessage.success('已填入 AI 首选诊断，可在此基础上修改')
  }
}

async function handleArchive() {
  if (submitting.value || !report.value) {
    return
  }
  doctorCommentTouched.value = true

  // 有未处理 HIGH 缺陷时直接交由后端校验返回 409（保证归档拦截演示真实走后端校验并展示 requestId 级拦截）
  if (openHighCount.value === 0 && !doctorComment.value.trim()) {
    ElMessage.warning('请填写医生复核意见后再归档')
    commentInputRef.value?.focus()
    return
  }

  const revised = {}
  if (revisedForm.finalDiagnosis && revisedForm.finalDiagnosis.trim()) {
    revised.finalDiagnosis = revisedForm.finalDiagnosis.trim()
  }
  if (revisedForm.riskLevelOverride) {
    revised.riskLevelOverride = revisedForm.riskLevelOverride
  }
  if (revisedForm.clinicalNotes && revisedForm.clinicalNotes.trim()) {
    revised.clinicalNotes = revisedForm.clinicalNotes.trim()
  }

  const payload = {
    doctorComment: (doctorComment.value || '').trim(),
    revisedStructured: Object.keys(revised).length > 0 ? revised : null
  }

  submitting.value = true
  try {
    await submitReview(reportId.value, payload)
    ElMessage.success('复核归档成功')
    await loadAll()
    ElMessageBox.confirm('归档成功！是否前往工作台查看最新统计？', '归档完成', {
      confirmButtonText: '前往工作台',
      cancelButtonText: '留在本页',
      type: 'success'
    })
      .then(() => {
        router.push('/workbench')
      })
      .catch(() => {
        // 医生选择留在本页
      })
  } catch (err) {
    const code = err && err.code
    const msg = (err && err.message) || '复核归档失败'
    if (code === 409) {
      const hasHigh = openHighCount.value > 0 || msg.includes('质控缺陷') || msg.includes('未处理')
      const guide = () => {
        if (hasHigh) {
          qcPanelRef.value?.focusFirstOpenHigh()
          const firstHigh = qcIssues.value.find(
            (i) => i.severity === 'HIGH' && i.handleStatus === 'OPEN'
          )
          if (firstHigh) {
            locateIssue(firstHigh)
          }
        }
      }
      ElMessageBox.alert(msg, code ? `质控拦截（${code}）` : '归档提示', {
        confirmButtonText: hasHigh ? '去处置严重缺陷' : '我知道了',
        type: 'warning'
      })
        .then(guide)
        .catch(guide)
      if (
        msg.includes('已被新版本替代') ||
        msg.includes('已完成复核归档') ||
        msg.includes('历史病历版本') ||
        msg.includes('已变更')
      ) {
        loadAll()
      }
    } else {
      ElMessage.error(msg)
    }
  } finally {
    submitting.value = false
  }
}

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    router.push('/reports')
  }
}

function goAnalysisPage() {
  router.push(`/records/${report.value.recordId}/analysis?reportId=${report.value.reportId}`)
}

function genderText(gender) {
  if (gender === 'MALE') return '男'
  if (gender === 'FEMALE') return '女'
  return '未知'
}

function formatTime(val) {
  return val ? String(val).replace('T', ' ').slice(0, 19) : '-'
}
</script>

<style scoped>
.record-review-page {
  width: 100%;
}

.toolbar-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 12px 18px;
  margin-bottom: 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.title-block {
  min-width: 0;
}

.main-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
  display: flex;
  align-items: center;
  gap: 8px;
}

.version-tag {
  font-weight: 500;
}

.sub-title {
  font-size: 12px;
  color: #8c9bad;
  margin-top: 4px;
}

.sep {
  margin: 0 6px;
  color: #d5dce6;
}

.tag-group {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.review-split {
  display: flex;
  gap: 16px;
  align-items: stretch;
  height: calc(100vh - 232px);
  min-height: 520px;
}

.review-left {
  flex: 0 0 46%;
  min-width: 0;
  overflow-y: auto;
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 16px 18px;
}

.review-right {
  flex: 1;
  min-width: 0;
  overflow-y: auto;
  padding-right: 2px;
}

.patient-bar {
  background: #f8fafc;
  border: 1px solid #e8ecf2;
  border-radius: 8px;
  padding: 10px 12px;
  margin-bottom: 12px;
}

.patient-main {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}

.patient-name {
  font-size: 15px;
  color: #1f2d3d;
}

.patient-meta {
  font-size: 13px;
  color: #5c6b7f;
}

.allergy-tag {
  max-width: 100%;
  height: auto;
  white-space: normal;
  line-height: 1.4;
  padding-top: 3px;
  padding-bottom: 3px;
}

.ai-summary-collapse {
  margin-bottom: 14px;
  border-top: none;
}

.ai-summary-body {
  font-size: 12.5px;
}

.ai-block-label {
  font-weight: 600;
  color: #1f2d3d;
  margin-top: 4px;
}

.ai-text {
  margin: 4px 0 10px;
  color: #455366;
  line-height: 1.65;
}

.diag-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.raw-section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  padding-bottom: 8px;
  border-bottom: 1px solid #e8ecf2;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f2d3d;
}

.raw-text-box {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 14px;
  line-height: 1.85;
  color: #1f2d3d;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
  padding-bottom: 12px;
}

.section-card {
  background: #ffffff;
  border-radius: 10px;
  box-shadow: 0 2px 8px rgba(15, 31, 56, 0.06);
  padding: 14px 18px;
  margin-top: 12px;
}

.borderless-collapse {
  border-top: none;
  border-bottom: none;
}

.borderless-collapse :deep(.el-collapse-item__header) {
  border-bottom: none;
  font-weight: 600;
}

.section-card-title {
  font-size: 15px;
  font-weight: 600;
  color: #1f2d3d;
}

.revise-tip {
  margin-bottom: 12px;
}

.field-extra {
  width: 100%;
  margin-top: 2px;
  line-height: 1.2;
}

.field-extra .el-button {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  display: block;
}

.archive-title {
  margin-bottom: 10px;
}

.reviewed-info-bar {
  background: #f6ffed;
  color: #389e0d;
  border: 1px solid #b7eb8f;
  border-radius: 6px;
  padding: 6px 10px;
  font-size: 12px;
  margin-bottom: 10px;
}

.comment-label {
  font-size: 13.5px;
  font-weight: 600;
  color: #1f2d3d;
  margin-bottom: 6px;
}

.required-star {
  color: #cf1322;
  margin-left: 2px;
}

.comment-error-tip {
  color: #cf1322;
  font-size: 12px;
  margin-top: 4px;
}

.open-high-alert {
  margin-top: 12px;
  align-items: flex-start;
}

.open-high-alert :deep(.el-alert__title) {
  line-height: 1.5;
  word-break: break-word;
}

.submit-review-btn {
  width: 100%;
  margin-top: 14px;
  font-weight: 600;
  letter-spacing: 1px;
}

.superseded-tip {
  margin-top: 8px;
  text-align: center;
  font-size: 12px;
  color: #cf1322;
}

@media (max-width: 992px) {
  .review-split {
    flex-direction: column;
    height: auto;
  }
  .review-left {
    flex: 1 1 auto;
    max-height: 480px;
  }
  .review-right {
    overflow: visible;
  }
}
</style>
