<template>
  <div class="record-review-page" v-loading="loading">
    <!-- 加载失败空态 -->
    <el-result
      v-if="loadError && !report"
      icon="error"
      title="无法加载复核报告"
      :sub-title="loadError"
    >
      <template #extra>
        <el-button type="primary" @click="loadAll">重新加载</el-button>
        <el-button text @click="router.push('/reports')">返回历史报告</el-button>
      </template>
    </el-result>

    <template v-if="report">
      <!-- 极简单行页头 -->
      <header class="page-head no-print">
        <div class="head-left">
          <button type="button" class="back-link" aria-label="返回" @click="goBack">
            <el-icon><ArrowLeft /></el-icon>
            <span>返回</span>
          </button>
          <span class="head-sep" aria-hidden="true">/</span>
          <span v-if="report.versionNo" class="version-code">v{{ report.versionNo }}</span>
          <span v-if="report.source === 'MOCK'" class="record-no">演示报告</span>
          <span class="record-no">{{ report.recordNo || '-' }}</span>
        </div>

        <div class="head-right">
          <span class="head-status" :class="riskStatusTone">
            <el-icon v-if="isHighRisk"><WarningFilled /></el-icon>
            <span>{{ riskStatusText }}</span>
          </span>
          <button type="button" class="ghost-link" @click="goAnalysisPage">
            查看分析报告
          </button>
        </div>
      </header>

      <!-- 50:50 双栏工作区（桌面端锁定视口高度，仅两栏各自滚动） -->
      <div class="review-split" :style="splitStyle">
        <!-- 左栏：章节化临床病历原文阅读器（默认仅高亮当前选中问题关联原文） -->
        <ClinicalRecordReader
          ref="readerRef"
          :raw-content="report.rawContent || ''"
          :patient="report.patient || {}"
          :ranges="qcRanges"
          :active-key="activeQcKey"
          :show-all-highlights="showAllHighlights"
          @mark-click="handleMarkClick"
          @toggle-all-highlights="showAllHighlights = $event"
          @head-resize="readerHeadHeight = $event"
        />

        <!-- 右栏：渐进式质控复核工作区 + 固定底部提交条 -->
        <section class="review-workspace" aria-label="质控复核工作区">
          <div class="review-scroll">
            <!-- 质控复核核心流程（单条聚焦展开） -->
            <div v-if="qcState !== 'ready'" class="qc-status" role="status">
              <template v-if="qcState === 'loading'">正在加载质控数据…</template>
              <template v-else>
                <strong>{{ qcState === 'error' ? '质控数据加载失败' : '暂无质控数据' }}</strong>
                <span>暂时无法确认待处理问题，重新加载后可继续复核。</span>
                <el-button plain @click="loadQcIssues(true)">重新加载质控</el-button>
              </template>
            </div>
            <qc-panel
              v-show="qcState === 'ready'"
              :key="report.reportId"
              ref="qcPanelRef"
              :issues="qcIssues"
              :score="report.qcSummaryScore"
              :raw-length="(report.rawContent || '').length"
              :refreshing="refreshing || submitting"
              @handling="handling = $event"
              :readonly="isReadonly"
              @handled="loadQcIssues(true)"
              @conflict="loadQcIssues(true)"
              @locate="locateIssue"
            />

            <!-- 按需展开：AI 摘要与疑似诊断参考 -->
            <div class="disclosure-block">
              <button
                type="button"
                class="disclosure-head"
                :aria-expanded="showAiSummary"
                @click="showAiSummary = !showAiSummary"
              >
                <el-icon class="disc-arrow" :class="{ open: showAiSummary }"><ArrowRight /></el-icon>
                <span>AI 摘要与疑似诊断参考</span>
              </button>
              <transition name="disc-fade">
                <div v-if="showAiSummary" class="disclosure-body">
                  <div class="sub-label">风险判定依据</div>
                  <p class="sub-prose">{{ report.riskReason || '暂无' }}</p>
                  <div class="sub-label">病情摘要</div>
                  <p class="sub-prose">{{ report.summary || '暂无摘要' }}</p>
                  <div class="sub-label">疑似诊断</div>
                  <div v-if="diagnosesList.length" class="diag-plain-list">
                    <span v-for="(d, idx) in diagnosesList" :key="idx" class="diag-plain-item">
                      {{ d.name }}
                    </span>
                  </div>
                  <p v-else class="sub-prose">暂无诊断数据</p>
                </div>
              </transition>
            </div>

            <!-- 按需展开：人工修正（不覆盖 AI 原结论） -->
            <div class="disclosure-block">
              <button
                type="button"
                class="disclosure-head"
                :aria-expanded="showRevisedForm"
                @click="showRevisedForm = !showRevisedForm"
              >
                <el-icon class="disc-arrow" :class="{ open: showRevisedForm }"><ArrowRight /></el-icon>
                <span>医生人工修正（选填）</span>
              </button>
              <transition name="disc-fade">
                <div v-if="showRevisedForm" class="disclosure-body">
                  <p class="revised-hint">单独保存至修正记录，不覆盖 AI 原始结论。</p>
                  <el-form label-position="top" size="small">
                    <el-form-item label="修正后最终诊断">
                      <el-input
                        v-model="revisedForm.finalDiagnosis"
                        type="textarea"
                        :rows="2"
                        maxlength="300"
                        show-word-limit
                        :disabled="isReadonly"
                        placeholder="请结合临床核实后填写"
                      />
                      <button
                        v-if="diagnosesList.length && !isReadonly"
                        type="button"
                        class="fill-diag-btn"
                        @click="fillAiDiagnosis"
                      >
                        填入 AI 第一条诊断参考：{{ diagnosesList[0].name }}
                      </button>
                    </el-form-item>
                    <el-form-item label="调整风险等级">
                      <el-select
                        v-model="revisedForm.riskLevelOverride"
                        clearable
                        :disabled="isReadonly"
                        placeholder="保留 AI 风险等级"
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
                        :rows="2"
                        maxlength="1000"
                        show-word-limit
                        :disabled="isReadonly"
                        placeholder="记录关键禁忌或临床处置补充说明"
                      />
                    </el-form-item>
                  </el-form>
                </div>
              </transition>
            </div>
          </div>

          <!-- 固定底部复核提交区（滚动长质控清单时关键操作仍触手可及） -->
          <footer class="archive-footer no-print">
            <div v-if="report.reviewedByName || report.reviewedAt" class="reviewed-line">
              最近复核：{{ report.reviewedByName || '-' }} · {{ formatTime(report.reviewedAt) }}
            </div>

            <div v-if="!isReadonly && openHighCount > 0" class="blocker-line" role="alert">
              <el-icon><WarningFilled /></el-icon>
              <span>归档前请先处理 {{ openHighCount }} 项严重缺陷</span>
              <button type="button" class="continue-btn" @click="qcPanelRef?.focusFirstOpenHigh()">
                继续处理 <el-icon><ArrowRight /></el-icon>
              </button>
            </div>

            <div class="archive-row">
              <el-input
                ref="commentInputRef"
                v-model="doctorComment"
                type="textarea"
                :autosize="{ minRows: 1, maxRows: 4 }"
                resize="none"
                aria-label="医生复核意见"
                maxlength="2000"
                :disabled="isReadonly"
                placeholder="填写医生复核意见（必填）"
                class="comment-input"
                @blur="doctorCommentTouched = true"
              />
              <el-button
                type="primary"
                class="archive-btn"
                :loading="submitting"
                :disabled="archiveBlocked"
                @click="handleArchive"
              >
                {{ submitButtonLabel }}
              </el-button>
            </div>

            <div v-if="doctorCommentTouched && !doctorComment.trim() && !isReadonly && !archiveBlocked" class="comment-error">
              请填写医生复核意见后再归档
            </div>
            <div v-if="readonlyTip" class="readonly-note">
              {{ readonlyTip }}
            </div>
          </footer>
        </section>
      </div>
    </template>
  </div>
</template>

<script setup>
import { verifyEvidenceRange } from '../utils/evidenceRange'
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import ClinicalRecordReader from '../components/ClinicalRecordReader.vue'
import QcPanel from '../components/QcPanel.vue'
import { getReportDetail, listQcIssues, submitReview } from '../api/review'
import { getRecordDetail } from '../api/analysis'

const route = useRoute()
const router = useRouter()
const reportId = computed(() => Number(route.params.reportId))

const loading = ref(false)
const submitting = ref(false)
const report = ref(null)
const recordDetail = ref(null)
const qcIssues = ref([])
const qcState = ref('loading')
const refreshing = ref(false)
const handling = ref(false)
let loadSequence = 0
const loadError = ref('')

const doctorComment = ref('')
const doctorCommentTouched = ref(false)
const commentInputRef = ref(null)

const revisedForm = reactive({
  finalDiagnosis: '',
  riskLevelOverride: '',
  clinicalNotes: ''
})

// 渐进披露开关：默认收起次要面板与全局高亮
const showAiSummary = ref(false)
const showRevisedForm = ref(false)
const showAllHighlights = ref(false)

const activeQcKey = ref('')
const readerHeadHeight = ref(0)
const splitStyle = computed(() =>
  readerHeadHeight.value > 0 ? { '--reader-head-height': `${readerHeadHeight.value}px` } : {}
)
const readerRef = ref(null)
const qcPanelRef = ref(null)

const diagnosesList = computed(() => (Array.isArray(report.value?.diagnoses) ? report.value.diagnoses : []))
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
const isReadonly = computed(() => report.value?.status !== 'PENDING_REVIEW' || !recordDetail.value || isVersionMismatch.value)

const isHighRisk = computed(() => String(report.value?.riskLevel || '').toUpperCase() === 'HIGH')

const riskStatusText = computed(() => {
  const riskMap = { HIGH: '高风险', MEDIUM: '中风险', LOW: '低风险' }
  const statusMap = {
    PENDING_REVIEW: '待复核',
    REVIEWED: '已归档',
    SUPERSEDED: '已替代'
  }
  const r = riskMap[String(report.value?.riskLevel || '').toUpperCase()] || '未评估'
  const s = statusMap[String(report.value?.status || '').toUpperCase()] || '待处理'
  return `${r} · ${s}`
})

const riskStatusTone = computed(() => {
  const r = String(report.value?.riskLevel || '').toUpperCase()
  if (r === 'HIGH') return 'tone-danger'
  if (r === 'MEDIUM') return 'tone-warn'
  if (isArchived.value) return 'tone-ok'
  return 'tone-muted'
})

const submitButtonLabel = computed(() => {
  if (isSuperseded.value) return '已被替代（只读）'
  if (isArchived.value) return '已归档（只读）'
  if (isVersionMismatch.value) return '非当前报告（只读）'
  return '确认复核归档'
})

const readonlyTip = computed(() => {
  if (isSuperseded.value) return '该报告已被新版本替代，请前往最新报告进行复核。'
  if (isArchived.value) return '该报告已完成复核归档（只读），历史结论永久保留。'
  if (isVersionMismatch.value) return '该报告对应历史版本或已非当前有效报告（只读）。'
  return ''
})

const openHighCount = computed(
  () => qcIssues.value.filter((i) => i.severity === 'HIGH' && i.handleStatus === 'OPEN').length
)

const archiveBlocked = computed(() =>
  isReadonly.value || loading.value || qcState.value !== 'ready' || refreshing.value ||
  handling.value || openHighCount.value > 0
)

const qcRanges = computed(() =>
  qcIssues.value
    .filter(q => Number.isInteger(q.startOffset) && Number.isInteger(q.endOffset) &&
      q.startOffset >= 0 && q.endOffset > q.startOffset && q.endOffset <= (report.value?.rawContent || '').length)
    .map((q) => ({
      startOffset: q.startOffset,
      endOffset: q.endOffset,
      evidenceKey: 'qc-' + q.id,
      active: activeQcKey.value === 'qc-' + q.id
    }))
)

watch(reportId, loadAll, { immediate: true })
onBeforeUnmount(() => { loadSequence++ })

async function loadAll() {
  const id = reportId.value
  const seq = ++loadSequence
  submitting.value = false
  loading.value = true
  loadError.value = ''
  report.value = null
  recordDetail.value = null
  qcState.value = 'loading'
  qcIssues.value = []
  activeQcKey.value = ''
  showAllHighlights.value = false
  handling.value = false
  refreshing.value = false
  try {
    if (!Number.isSafeInteger(id) || id <= 0) throw new Error('报告编号无效')
    const detail = await getReportDetail(id)
    if (seq !== loadSequence) return
    if (detail?.reportId !== id || !detail.recordId) throw new Error('无法核对报告信息')
    // 待复核报告必须核对当前版本和最新报告指针。已归档、已替代报告始终只读。
    const record = detail.status === 'PENDING_REVIEW' ? await getRecordDetail(detail.recordId) : null
    if (seq !== loadSequence) return
    if (detail.status === 'PENDING_REVIEW' && record?.id !== detail.recordId) {
      throw new Error('无法核对病历当前版本，请重新加载')
    }
    recordDetail.value = record
    applyServerFormValues(detail)
    report.value = detail
    await loadQcIssues()
    return seq
  } catch (err) {
    if (seq !== loadSequence) return
    report.value = null
    loadError.value = err?.message || '加载报告详情失败'
  } finally {
    if (seq === loadSequence) loading.value = false
  }
}

/** 失败或缺失不等于空列表。重试只更新质控，保留未提交的医生意见。 */
async function loadQcIssues(refreshDetail = false) {
  const seq = loadSequence
  if (refreshing.value) return
  refreshing.value = true
  if (qcState.value !== 'ready') qcState.value = 'loading'
  try {
    const id = reportId.value
    const [issuesResult, detailResult, recordResult] = await Promise.allSettled([
      listQcIssues(id),
      refreshDetail ? getReportDetail(id) : report.value,
      refreshDetail && report.value.status === 'PENDING_REVIEW'
        ? getRecordDetail(report.value.recordId) : recordDetail.value
    ])
    if (seq !== loadSequence) return
    const detail = detailResult.value
    if (detail?.reportId !== id || detail.recordId !== report.value.recordId ||
        detail.versionId !== report.value.versionId) throw new Error('无法核对最新报告')
    if (detail.status === 'PENDING_REVIEW' && recordResult.value?.id !== detail.recordId) {
      throw new Error('无法核对病历当前版本')
    }
    report.value = detail
    recordDetail.value = recordResult.value
    if (refreshDetail && isArchived.value) applyServerFormValues(detail)
    if (issuesResult.status === 'rejected') throw issuesResult.reason
    const list = issuesResult.value
    qcState.value = Array.isArray(list) ? 'ready' : 'missing'
    const raw = report.value?.rawContent || ''
    qcIssues.value = Array.isArray(list) ? list.map(item => verifyEvidenceRange(item, raw)) : []
  } catch {
    if (seq !== loadSequence) return
    qcState.value = 'error'
    qcIssues.value = []
  } finally {
    if (seq === loadSequence) {
      refreshing.value = false
      if (qcState.value !== 'ready') {
        activeQcKey.value = ''
        showAllHighlights.value = false
      }
    }
  }
}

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

async function locateIssue(issue) {
  const key = issue ? 'qc-' + issue.id : ''
  activeQcKey.value = key
  if (!key) return
  await nextTick()
  if (activeQcKey.value === key) readerRef.value?.scrollToEvidence(key)
}

function handleMarkClick(evidenceKey) {
  const issue = qcIssues.value.find(i => 'qc-' + i.id === evidenceKey)
  if (issue) qcPanelRef.value?.focusIssue(issue.id)
}

function fillAiDiagnosis() {
  if (diagnosesList.value.length && diagnosesList.value[0].name) {
    revisedForm.finalDiagnosis = diagnosesList.value[0].name
    ElMessage.success('已填入 AI 第一条诊断参考')
  }
}

async function handleArchive() {
  if (submitting.value || archiveBlocked.value || !report.value) return
  doctorCommentTouched.value = true

  if (!doctorComment.value.trim()) {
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

  const seq = loadSequence
  submitting.value = true
  try {
    await submitReview(reportId.value, payload)
    if (seq !== loadSequence) return
    ElMessage.success('复核归档成功')
    const archivedSequence = await loadAll()
    if (loadSequence !== archivedSequence || !isArchived.value) return
    ElMessageBox.confirm('归档成功！是否前往工作台查看最新统计？', '归档完成', {
      confirmButtonText: '前往工作台',
      cancelButtonText: '留在本页',
      type: 'success'
    })
      .then(() => {
        if (loadSequence === archivedSequence) router.push('/workbench')
      })
      .catch(() => {})
  } catch (err) {
    if (seq !== loadSequence) return
    const code = err && err.code
    const msg = (err && err.message) || '复核归档失败'
    if (code === 409) {
      const hasHigh = openHighCount.value > 0 || msg.includes('质控缺陷') || msg.includes('未处理')
      if (hasHigh) await loadQcIssues()
      if (seq !== loadSequence) return
      const guide = () => {
        if (hasHigh && seq === loadSequence) qcPanelRef.value?.focusFirstOpenHigh()
      }
      ElMessageBox.alert(msg, code ? `质控拦截（${code}）` : '归档提示', {
        confirmButtonText: hasHigh ? '去处置严重缺陷' : '我知道了',
        type: 'warning'
      })
        .then(guide)
        .catch(guide)
      if (!hasHigh) loadAll()
    } else {
      ElMessage.error(msg)
    }
  } finally {
    if (seq === loadSequence) submitting.value = false
  }
}

function goBack() {
  if (window.history.length > 1) router.back()
  else router.push('/reports')
}

function goAnalysisPage() {
  router.push(`/records/${report.value.recordId}/analysis?reportId=${report.value.reportId}`)
}

function formatTime(val) {
  return val ? String(val).replace('T', ' ').slice(0, 19) : '-'
}
</script>

<style scoped>
.record-review-page {
  width: 100%;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* 极简单行页头 */
.page-head {
  flex-shrink: 0;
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
}

.back-link:hover {
  color: var(--text-main, #10242d);
  background: #ededed;
}

.head-sep {
  color: #c5d1d2;
}

.version-code {
  font-family: var(--font-mono);
  font-size: var(--font-xs, 12px);
  font-weight: 600;
  color: var(--primary-color, #0d827a);
}

.record-no {
  font-family: var(--font-mono);
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

.head-status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
}

.tone-danger { color: var(--danger-color, #b83b3b); }
.tone-warn { color: var(--warning-color, #a36718); }
.tone-ok { color: var(--success-color, #1d7d61); }
.tone-muted { color: var(--text-secondary, #4d656d); }

.ghost-link {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-family: inherit;
  font-size: var(--font-xs, 12px);
  font-weight: 500;
  height: 28px;
  padding: 0 11px;
  border-radius: 6px;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease;
}

.ghost-link:hover {
  color: var(--text-main, #10242d);
  background: #ededed;
}

/* 50:50 双栏 */
.review-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  background: var(--card-bg);
  border-radius: var(--card-radius);
  overflow: hidden;
}

/* 右栏复核工作区 */
.review-workspace {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border-left: 1px solid var(--border-soft);
  overflow: hidden;
}

.review-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 var(--panel-inset) 24px;
}

/* 次要信息折叠块 */
.disclosure-block {
  margin-top: 16px;
  border-top: 1px solid var(--border-soft, #ededed);
  padding-top: 6px;
}

.disclosure-head {
  appearance: none;
  border: none;
  background: transparent;
  width: 100%;
  padding: 8px 2px;
  display: flex;
  align-items: center;
  gap: 8px;
  font-family: inherit;
  font-size: 15px;
  font-weight: 600;
  color: var(--text-main);
  cursor: pointer;
}

.disclosure-head:hover {
  color: var(--text-main, #10242d);
}

.disc-arrow {
  font-size: 13px;
  color: var(--text-muted, #82979d);
  transition: transform 0.2s ease, color 0.15s ease;
}

.disc-arrow.open {
  transform: rotate(90deg);
  color: var(--primary-color, #0d827a);
}

.disclosure-body {
  padding: 8px 4px 12px 22px;
}

.sub-label {
  font-size: var(--reading-size);
  font-weight: 600;
  color: var(--text-secondary, #4d656d);
  margin-top: 8px;
}

.sub-label:first-child {
  margin-top: 0;
}

.sub-prose {
  margin: 4px 0 10px;
  font-size: var(--reading-size);
  line-height: 1.8;
  color: var(--reading-color);
  overflow-wrap: anywhere;
  max-width: var(--reading-width);
}

.diag-plain-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 6px;
}

.diag-plain-item {
  font-size: var(--font-sm, 13px);
  color: var(--text-main, #10242d);
}

.diag-plain-item + .diag-plain-item::before { content: "、"; }

.revised-hint {
  margin: 0 0 12px;
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

.fill-diag-btn {
  appearance: none;
  border: none;
  background: transparent;
  padding: 4px 0 0;
  color: var(--primary-color, #0d827a);
  font-family: inherit;
  font-size: var(--font-xs, 12px);
  cursor: pointer;
}

/* 固定底部归档操作栏 */
.archive-footer {
  flex-shrink: 0;
  padding: 12px var(--panel-inset) 14px;
  border-top: 1px solid var(--border-color, #dedede);
  background: #fbfdfd;
}

.reviewed-line {
  font-size: var(--font-xs, 12px);
  color: var(--success-color, #1d7d61);
  margin-bottom: 8px;
}

.blocker-line {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--danger-color, #b83b3b);
  margin-bottom: 8px;
}

.qc-status {
  display: grid;
  justify-items: center;
  gap: 12px;
  padding: 40px 12px;
  color: var(--text-secondary);
  text-align: center;
}

.qc-status strong {
  font-size: 16px;
  color: var(--text-main);
}

.continue-btn {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  margin-left: auto;
  padding: 4px;
  border: none;
  background: transparent;
  font: inherit;
  font-weight: 600;
  color: var(--primary-hover);
  cursor: pointer;
}

.archive-btn.is-disabled {
  background: #e8edec;
  color: #687575;
  border-color: var(--border-hover);
}

.comment-input :deep(textarea) {
  padding: 7px 16px;
  font-family: var(--font-sans);
  font-size: var(--font-base, 14px);
  line-height: 20px;
  min-height: 36px !important;
  border-radius: 18px;
}

.archive-row {
  display: flex;
  align-items: flex-end;
  gap: 10px;
}

.comment-input {
  flex: 1;
}

.archive-btn {
  height: 36px;
  flex-shrink: 0;
  padding: 0 18px;
}

.comment-error {
  margin-top: 6px;
  font-size: var(--font-xs, 12px);
  color: var(--danger-color, #b83b3b);
}

.readonly-note {
  margin-top: 6px;
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

.disc-fade-enter-active,
.disc-fade-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.disc-fade-enter-from,
.disc-fade-leave-to {
  opacity: 0;
  transform: translateY(-3px);
}

@media (max-width: 992px) {
  .review-workspace {
    border-left: none;
    border-top: 1px solid var(--border-soft);
  }
  .review-split {
    grid-template-columns: 1fr;
    height: auto;
  }
  .archive-row {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
