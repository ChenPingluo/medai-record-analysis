<template>
  <div class="analysis-page">
    <!-- 医疗 AI 合规免责声明（顶部常驻） -->
    <disclaimer-banner />

    <!-- 顶部工具条卡片 -->
    <div class="page-card toolbar-card no-print">
      <div class="toolbar-left">
        <el-button @click="goBack">
          <el-icon><ArrowLeft /></el-icon>
          <span>返回</span>
        </el-button>
        <div class="record-title-wrap">
          <div class="record-title" :title="displayTitle">{{ displayTitle }}</div>
          <div v-if="recordNoText" class="record-no">病历号：{{ recordNoText }}</div>
        </div>
        <el-select
          v-model="selectedVersionId"
          class="version-select"
          placeholder="选择病历版本"
          @change="handleVersionChange"
        >
          <el-option
            v-for="v in versions"
            :key="versionKeyOf(v)"
            :label="versionOptionLabel(v)"
            :value="versionKeyOf(v)"
          />
        </el-select>
      </div>

      <div class="toolbar-badges">
        <status-tag :status="displayStatusTag" />
        <risk-tag v-if="report && report.riskLevel" :level="report.riskLevel" />
        <el-tag
          v-if="report"
          :type="report.source === 'MOCK' ? 'warning' : 'success'"
          effect="plain"
          size="small"
        >
          {{ report.source === 'MOCK' ? 'Mock 演示' : (report.source === 'REAL' ? 'DeepSeek 实时' : report.source) }}
        </el-tag>
        <span v-if="report && report.modelName" class="meta-text">模型：{{ report.modelName }}</span>
        <span v-else-if="modelPreviewInfo && modelPreviewInfo.modelName" class="meta-text">
          生效模型：{{ modelPreviewInfo.modelName }}（{{ modelPreviewInfo.modelSourceLabel }}）
        </span>
        <span v-if="durationText" class="meta-text">耗时：{{ durationText }}</span>
      </div>

      <div class="toolbar-actions">
        <el-tooltip
          :disabled="!isHistoricalVersion"
          content="仅支持对病历当前最新版本发起分析"
          placement="bottom"
        >
          <span>
            <el-button
              type="primary"
              :loading="analyzing"
              :disabled="isHistoricalVersion"
              @click="handleAnalyze"
            >
              <el-icon v-if="!analyzing"><Refresh /></el-icon>
              <span>{{ analyzeButtonText }}</span>
            </el-button>
          </span>
        </el-tooltip>
        <el-button plain :disabled="!selectedVersionId" @click="openInputPreview">
          <el-icon><View /></el-icon>
          <span>脱敏预览</span>
        </el-button>
        <el-button type="primary" plain @click="openChatDrawer">
          <el-icon><ChatDotRound /></el-icon>
          <span>AI 病历助手</span>
        </el-button>
        <el-button
          type="success"
          plain
          :disabled="!report"
          @click="goReview"
        >
          <el-icon><Stamp /></el-icon>
          <span>前往质控复核<template v-if="report && report.qcSummaryScore != null"> ({{ report.qcSummaryScore }}分)</template></span>
        </el-button>
        <el-button plain :disabled="!report" @click="handleExport">
          <el-icon><Download /></el-icon>
          <span>导出报告</span>
        </el-button>
      </div>
    </div>

    <!-- 历史病历版本只读提示 -->
    <el-alert
      v-if="isHistoricalVersion"
      class="no-print"
      type="warning"
      show-icon
      :closable="false"
      style="margin-bottom: 12px;"
    >
      <template #title>
        当前查看的是历史病历版本（{{ selectedVersionNoLabel }}，只读），仅支持对当前最新版本发起分析
        <el-button link type="primary" size="small" style="margin-left: 8px;" @click="switchToLatestVersion">
          切换至最新版本
        </el-button>
      </template>
    </el-alert>

    <!-- 历史已替代报告提示 -->
    <el-alert
      v-if="report && report.status === 'SUPERSEDED'"
      class="no-print"
      type="info"
      show-icon
      :closable="false"
      title="当前查看的是已被后续分析替代的历史报告"
      description="您可切换顶部版本下拉框查看最新版本报告，或点击「重新分析」生成最新结论。"
      style="margin-bottom: 12px;"
    />

    <!-- 主体左右分栏：46% 原文溯源 : 54% 结构化报告 -->
    <div v-loading="pageLoading" class="split-layout analysis-split">
      <!-- 左栏：病历原文溯源区 -->
      <div class="split-left left-raw-panel">
        <div class="pane-header">
          <div class="pane-title">
            <el-icon><Document /></el-icon>
            <span>病历原文溯源对照</span>
            <span class="pane-sub-tip">点击右侧证据可平滑定位高亮</span>
          </div>
        </div>

        <!-- 患者摘要与过敏警示 -->
        <div class="patient-summary-bar">
          <div class="patient-base">
            <strong>{{ patientBrief.name }}</strong>
            <span class="patient-sep">{{ genderLabel(patientBrief.gender) }}</span>
            <span v-if="patientBrief.age != null" class="patient-sep">{{ patientBrief.age }}岁</span>
          </div>
          <el-tag
            :type="isPositiveAllergy(patientBrief.allergyHistory) ? 'danger' : 'info'"
            size="small"
            effect="light"
          >
            过敏史：{{ patientBrief.allergyHistory || '未提及' }}
          </el-tag>
        </div>

        <!-- 原文安全切片渲染（严禁 v-html） -->
        <div ref="rawBoxRef" class="raw-content-box">
          <template v-for="(seg, i) in segments" :key="i">
            <mark
              v-if="seg.isMark"
              class="evidence-mark"
              :class="{ active: seg.active }"
              :data-evidence-id="seg.evidenceKey || ''"
              @click="handleMarkClick(seg.evidenceKey)"
            >{{ seg.text }}</mark>
            <span v-else>{{ seg.text }}</span>
          </template>
          <div v-if="!displayRawContent" class="raw-empty">暂无病历原文内容</div>
        </div>

        <div v-if="hasUnmatchedEvidence && report" class="unmatched-notice">
          <el-icon><InfoFilled /></el-icon>
          <span>部分 AI 引用未在原文中找到逐字匹配，已标记为「未定位」以防误导，请医生人工核实。</span>
        </div>

        <div class="legend-bar">
          <span class="legend-item"><i class="legend-color normal" />浅黄底：已定位证据</span>
          <span class="legend-item"><i class="legend-color active" />橙框脉冲：当前聚焦证据</span>
        </div>
      </div>

      <!-- 右栏：结构化结果 / 分析中 / 失败 / 未分析状态 -->
      <div class="split-right right-report-panel">
        <!-- 1. 分析中加载动效卡 -->
        <div v-if="analyzing" class="page-card analyzing-card">
          <div class="analyzing-header">
            <el-icon class="is-loading analyzing-icon"><Loading /></el-icon>
            <div>
              <div class="analyzing-title">DeepSeek 智能病历分析进行中…</div>
              <div class="analyzing-sub">正在分析版本 {{ selectedVersionNoLabel }}，请稍候（最长约 60 秒）</div>
            </div>
          </div>
          <div class="steps-box">
            <div
              v-for="(step, idx) in ANALYZE_STEPS"
              :key="idx"
              class="step-item"
              :class="{ active: analysisStep === idx, done: analysisStep > idx }"
            >
              <span class="step-index">
                <el-icon v-if="analysisStep > idx"><Check /></el-icon>
                <span v-else>{{ idx + 1 }}</span>
              </span>
              <span class="step-text">{{ step }}</span>
            </div>
          </div>
          <el-skeleton :rows="8" animated style="margin-top: 18px;" />
        </div>

        <!-- 2. 分析失败红色结果卡（可一键重试） -->
        <div v-else-if="failMessage" class="page-card failed-card">
          <el-result
            icon="error"
            title="智能分析失败"
            :sub-title="failMessage"
          >
            <template #extra>
              <div class="failed-actions">
                <el-button type="primary" @click="handleAnalyze">一键重试分析</el-button>
                <el-button @click="clearFailToReport">返回原文预览</el-button>
              </div>
              <div class="failed-tip">
                提示：若为 API Key 未配置或额度异常（502），请联系管理员配置环境变量 DEEPSEEK_API_KEY 或开启 Mock 演示模式后重试；超时（504）可直接点击重试。
              </div>
            </template>
          </el-result>
        </div>

        <!-- 3. 已加载分析报告：4 张结构化卡片 -->
        <template v-else-if="report">
          <!-- 卡片一：风险预警与病情摘要 -->
          <div class="page-card report-card">
            <div class="risk-banner" :style="riskBannerStyle">
              <div class="risk-banner-top">
                <div class="risk-title">
                  <span>综合风险等级：{{ riskLabel(report.riskLevel) }}</span>
                  <risk-tag :level="report.riskLevel" />
                </div>
                <div class="qc-score-badge" :class="qcScoreClass" title="点击查看质控详情" @click="goReview">
                  质控分 {{ report.qcSummaryScore != null ? report.qcSummaryScore : '-' }}
                </div>
              </div>
              <p v-if="report.riskReason" class="risk-reason">{{ report.riskReason }}</p>
            </div>
            <div class="summary-section">
              <div class="section-sub-title">病情精炼摘要</div>
              <p class="summary-text">{{ report.summary || '暂无摘要' }}</p>
            </div>
            <div v-if="report.reviewedByName || report.doctorComment" class="reviewed-box">
              <div class="reviewed-line">
                <el-tag type="success" size="small">已人工复核</el-tag>
                <span v-if="report.reviewedByName" class="meta-text">复核医生：{{ report.reviewedByName }}</span>
                <span v-if="report.reviewedAt" class="meta-text">{{ report.reviewedAt }}</span>
              </div>
              <div v-if="report.doctorComment" class="reviewed-comment">复核意见：{{ report.doctorComment }}</div>
            </div>
          </div>

          <!-- 卡片二：关键信息结构化抽取 -->
          <div class="page-card report-card">
            <div class="card-title-row">
              <span class="card-title">1. 关键信息提取与原文溯源</span>
              <span class="card-hint">点击「📍 溯源」定位左侧原文</span>
            </div>

            <!-- 主诉 -->
            <div class="info-block">
              <div class="info-label">主诉</div>
              <div class="info-body">
                <div class="evidence-line">
                  <span class="evidence-value">{{ chiefComplaint.value || '未提及' }}</span>
                  <template v-if="isLocated(chiefComplaint)">
                    <el-button
                      link
                      type="primary"
                      size="small"
                      @click="focusEvidence('cc', chiefComplaint.startOffset, chiefComplaint.endOffset)"
                    >📍 溯源</el-button>
                  </template>
                  <span v-else class="unmatched-tag">未定位到原文，请人工核实</span>
                </div>
              </div>
            </div>

            <!-- 核心症状 -->
            <div class="info-block">
              <div class="info-label">核心症状</div>
              <div class="info-body">
                <div v-if="symptoms.length" class="tag-group">
                  <template v-for="(s, i) in symptoms" :key="i">
                    <el-tag
                      v-if="isLocated(s)"
                      class="clickable-tag"
                      type="primary"
                      effect="light"
                      @click="focusEvidence('sym-' + i, s.startOffset, s.endOffset)"
                    >{{ s.value || s.evidenceQuote }} 📍</el-tag>
                    <el-tooltip v-else content="未定位到原文，请人工核实" placement="top">
                      <el-tag class="unmatched-sym-tag" type="info" effect="plain">{{ s.value || '未提及' }}（未定位）</el-tag>
                    </el-tooltip>
                  </template>
                </div>
                <span v-else class="muted-text">未提取到明确症状条目</span>
              </div>
            </div>

            <!-- 既往史 -->
            <div class="info-block">
              <div class="info-label">既往史</div>
              <div class="info-body">
                <template v-if="pastHistory.length">
                  <div v-for="(p, i) in pastHistory" :key="i" class="evidence-line list-line">
                    <span class="dot">•</span>
                    <span class="evidence-value">{{ p.value || p.evidenceQuote }}</span>
                    <el-button
                      v-if="isLocated(p)"
                      link
                      type="primary"
                      size="small"
                      @click="focusEvidence('past-' + i, p.startOffset, p.endOffset)"
                    >📍 溯源</el-button>
                    <span v-else class="unmatched-tag">未定位到原文，请人工核实</span>
                  </div>
                </template>
                <span v-else class="muted-text">{{ patientBrief.pastHistory || '未提及' }}</span>
              </div>
            </div>

            <!-- 过敏史 -->
            <div class="info-block">
              <div class="info-label">过敏史</div>
              <div class="info-body">
                <div class="evidence-line">
                  <span class="evidence-value allergy-value">{{ allergyItem?.value || patientBrief.allergyHistory || '未提及' }}</span>
                  <el-button
                    v-if="allergyItem && isLocated(allergyItem)"
                    link
                    type="primary"
                    size="small"
                    @click="focusEvidence('alg', allergyItem.startOffset, allergyItem.endOffset)"
                  >📍 溯源</el-button>
                  <span v-else class="unmatched-tag">未定位到原文，请人工核实</span>
                </div>
              </div>
            </div>

            <!-- 异常指标表格 -->
            <div class="info-block">
              <div class="info-label">异常指标与阳性体征</div>
              <el-table :data="indicators" size="small" border stripe style="width: 100%;">
                <el-table-column prop="name" label="指标/检查" width="96" show-overflow-tooltip />
                <el-table-column prop="value" label="数值/表现" min-width="135" show-overflow-tooltip />
                <el-table-column prop="interpretation" label="临床意义" min-width="165" show-overflow-tooltip />
                <el-table-column label="原文定位" width="104" align="center">
                  <template #default="{ row, $index }">
                    <el-button
                      v-if="isLocated(row)"
                      link
                      type="primary"
                      size="small"
                      @click="focusEvidence('ind-' + $index, row.startOffset, row.endOffset)"
                    >📍 定位</el-button>
                    <el-tooltip v-else content="未定位到原文，请人工核实" placement="top">
                      <span class="unmatched-plain">未定位</span>
                    </el-tooltip>
                  </template>
                </el-table-column>
                <template #empty>暂无异常指标记录</template>
              </el-table>
            </div>
          </div>

          <!-- 卡片三：疑似诊断参考 -->
          <div class="page-card report-card">
            <div class="card-title-row">
              <span class="card-title">2. 疑似诊断参考（AI 辅助）</span>
              <span class="card-hint">共 {{ diagnoses.length }} 项</span>
            </div>
            <div v-if="diagnoses.length" class="diag-list">
              <div v-for="(d, i) in diagnoses" :key="i" class="diag-item">
                <div class="diag-head">
                  <span class="diag-name">{{ d.name }}</span>
                  <el-tag :type="confidenceTagType(d.confidence)" size="small" effect="dark" round>
                    {{ confidenceLabel(d.confidence) }}
                  </el-tag>
                </div>
                <div class="diag-basis">诊断依据：{{ d.basis || '暂无说明' }}</div>
                <div
                  v-if="d.evidenceQuote"
                  class="evidence-quote-block"
                  :class="{ clickable: isLocated(d) }"
                  @click="handleQuoteClick('diag-' + i, d)"
                >
                  原文摘录：“{{ d.evidenceQuote }}”
                </div>
                <div class="diag-footer">
                  <el-button
                    v-if="isLocated(d)"
                    link
                    type="primary"
                    size="small"
                    @click="focusEvidence('diag-' + i, d.startOffset, d.endOffset)"
                  >📍 查看原文依据</el-button>
                  <span v-else class="unmatched-tag">未定位到原文，请人工核实</span>
                </div>
              </div>
            </div>
            <div v-else class="muted-text">暂无疑似诊断建议</div>
          </div>

          <!-- 卡片四：临床辅助建议 -->
          <div class="page-card report-card">
            <div class="card-title-row">
              <span class="card-title">3. 临床辅助建议</span>
            </div>
            <div class="suggest-group">
              <div class="suggest-sub-title">进一步检查建议</div>
              <ul v-if="suggestions.furtherExams && suggestions.furtherExams.length" class="suggest-list">
                <li v-for="(item, idx) in suggestions.furtherExams" :key="'exam-' + idx">{{ item }}</li>
              </ul>
              <div v-else class="muted-text">暂无检查建议</div>
            </div>

            <div class="suggest-group">
              <div class="suggest-sub-title warn">用药注意事项与禁忌警示</div>
              <ul v-if="suggestions.medicationNotes && suggestions.medicationNotes.length" class="suggest-list">
                <li
                  v-for="(item, idx) in suggestions.medicationNotes"
                  :key="'med-' + idx"
                  class="med-note-item"
                  :class="{ urgent: isUrgentMedNote(item) }"
                >{{ item }}</li>
              </ul>
              <div v-else class="muted-text">暂无用药提醒</div>
            </div>

            <div class="suggest-group">
              <div class="suggest-sub-title">随访与处置建议</div>
              <ul v-if="suggestions.followUp && suggestions.followUp.length" class="suggest-list">
                <li v-for="(item, idx) in suggestions.followUp" :key="'follow-' + idx">{{ item }}</li>
              </ul>
              <div v-else class="muted-text">暂无随访建议</div>
            </div>
          </div>
        </template>

        <!-- 4. 未分析空态卡片（左侧仍展示该版本原文） -->
        <div v-else class="page-card empty-card">
          <el-empty :description="isHistoricalVersion ? '该历史版本未生成分析报告（仅支持对当前最新版本发起分析）' : '该版本尚未生成分析报告'">
            <el-button v-if="!isHistoricalVersion" type="primary" size="large" @click="handleAnalyze">
              <el-icon><MagicStick /></el-icon>
              <span>立即发起 DeepSeek 分析</span>
            </el-button>
            <el-button v-else type="primary" plain size="large" @click="switchToLatestVersion">
              切换至最新版本
            </el-button>
            <div class="empty-tip">将自动结合脱敏后的患者档案、既往史与当前版本原文进行结构化抽取与三级溯源定位</div>
          </el-empty>
        </div>
      </div>
    </div>

    <!-- 右侧滑出：AI 病历助手多轮问答抽屉 -->
    <el-drawer
      v-model="chatDrawerVisible"
      size="460px"
      :destroy-on-close="false"
      class="chat-drawer"
    >
      <template #header>
        <div class="drawer-header">
          <div>
            <div class="drawer-title">AI 病历助手</div>
            <div class="drawer-subtitle">
              基于病历 v{{ chatVersionNoLabel }}（仅携带该版本对话上下文）· 已自动去除姓名并脱敏证件/电话
            </div>
            <div v-if="modelPreviewInfo && modelPreviewInfo.modelName" class="drawer-model-meta">
              生效模型：{{ modelPreviewInfo.modelName }}（来源：{{ modelPreviewInfo.modelSourceLabel }}）
            </div>
          </div>
          <el-button
            link
            type="danger"
            size="small"
            :disabled="sending || (!chatMessages.length && !pendingQuestion)"
            @click="handleClearChats"
          >清空记录</el-button>
        </div>
      </template>

      <div class="chat-container">
        <div class="quick-questions">
          <el-button
            v-for="q in QUICK_QUESTIONS"
            :key="q.label"
            size="small"
            round
            plain
            type="primary"
            :disabled="sending"
            @click="handleSendChat(q.text)"
          >⚡ {{ q.label }}</el-button>
        </div>

        <div ref="chatBodyRef" v-loading="chatLoading" class="chat-messages">
          <div v-if="!chatMessages.length && !pendingQuestion" class="chat-empty-tip">
            你好！我是本份病历的专属 AI 助手，已加载脱敏病历原文与患者过敏史。你可以点击上方快捷问题，或直接输入疑问开始多轮追问。
          </div>

          <div
            v-for="msg in chatMessages"
            :key="msg.id"
            class="chat-msg-row"
            :class="{ user: msg.role === 'user', 'other-version': isOtherVersionMsg(msg) }"
          >
            <div class="chat-bubble" :class="msg.role === 'user' ? 'user-bubble' : 'ai-bubble'">
              <div class="bubble-meta">
                <span>{{ msg.role === 'user' ? '我' : (msg.source === 'MOCK' ? 'AI 助手 · Mock 演示' : 'AI 助手 · DeepSeek') }}</span>
                <span v-if="msg.versionNo != null" class="msg-version-badge">v{{ msg.versionNo }}</span>
                <span v-if="isOtherVersionMsg(msg)" class="msg-other-ver-tip">其他版本（不计入当前上下文）</span>
              </div>
              <div class="bubble-text">{{ msg.content }}</div>
            </div>
          </div>

          <!-- 乐观展示中的提问与思考中占位 -->
          <div v-if="pendingQuestion" class="chat-msg-row user">
            <div class="chat-bubble user-bubble">
              <div class="bubble-meta">我</div>
              <div class="bubble-text">{{ pendingQuestion }}</div>
            </div>
          </div>
          <div v-if="pendingQuestion" class="chat-msg-row">
            <div class="chat-bubble ai-bubble thinking-bubble">
              <el-icon class="is-loading"><Loading /></el-icon>
              <span>AI 正在结合病历上下文思考…</span>
            </div>
          </div>
        </div>

        <div class="chat-input-area">
          <el-input
            v-model="chatInput"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            resize="none"
            :disabled="sending"
            placeholder="针对本份病历继续提问（Enter 发送，Shift+Enter 换行）"
            @keydown.enter.exact.prevent="handleSendChat()"
          />
          <div class="chat-input-footer">
            <span class="chat-disclaimer">回答仅供临床辅助参考，请以执业医师判断为准</span>
            <el-button
              type="primary"
              :loading="sending"
              :disabled="!chatInput.trim()"
              @click="handleSendChat()"
            >发送</el-button>
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- 模型发送前脱敏预览弹窗 -->
    <el-dialog
      v-model="previewDialogVisible"
      title="外发模型脱敏输入预览"
      width="720px"
      destroy-on-close
    >
      <div v-loading="previewLoading" class="preview-dialog-body">
        <template v-if="modelPreviewInfo">
          <div class="preview-meta-grid">
            <div><strong>当前版本：</strong>v{{ modelPreviewInfo.versionNo ?? '-' }}</div>
            <div><strong>运行模式：</strong>{{ modelPreviewInfo.mockEnabled ? 'Mock 演示（本地不外发）' : 'DeepSeek 实时' }}</div>
            <div><strong>生效模型：</strong>{{ modelPreviewInfo.modelName }}</div>
            <div><strong>配置来源：</strong>{{ modelPreviewInfo.modelSourceLabel }}（{{ modelPreviewInfo.modelSource }}）</div>
          </div>
          <div class="preview-rule-note">{{ modelPreviewInfo.precedenceRule }}</div>
          <el-alert
            type="success"
            :closable="false"
            show-icon
            style="margin: 10px 0;"
            :title="modelPreviewInfo.redactedCount > 0
              ? `已自动执行 ${modelPreviewInfo.redactedCount} 项脱敏：${(modelPreviewInfo.redactions || []).join('；')}`
              : '未检测到患者姓名、证件号或电话等敏感字段，以下为实际发送内容'"
          />
          <pre class="preview-text-box">{{ modelPreviewInfo.previewText }}</pre>
        </template>
      </div>
      <template #footer>
        <el-button type="primary" @click="previewDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import DisclaimerBanner from '../components/DisclaimerBanner.vue'
import RiskTag from '../components/RiskTag.vue'
import StatusTag from '../components/StatusTag.vue'
import { splitHighlightSegments } from '../utils/highlight'
import {
  triggerAnalysis,
  getReportDetail,
  previewModelInput,
  getRecordDetail,
  listRecordVersions,
  getVersionDetail,
  pageReports,
  exportReportMarkdown
} from '../api/analysis'
import { listChats, sendChat, clearChats } from '../api/chat'

const ANALYZE_STEPS = [
  '① 正在调用 DeepSeek 语义解析患者档案与病历原文…',
  '② 执行原文三级溯源定位（EXACT / FUZZY / UNMATCHED）…',
  '③ 运行病历质控规则引擎与 AI 语义质控融合评估…'
]

const QUICK_QUESTIONS = [
  { label: '排查用药禁忌', text: '请结合该患者过敏史排查当前病历用药禁忌' },
  { label: '总结重点异常指标', text: '请总结该病历的重点异常指标及临床意义' },
  { label: '起草患者随访宣教', text: '请为该患者起草一份简明的出院/门诊随访宣教' }
]

const route = useRoute()
const router = useRouter()
const recordId = computed(() => Number(route.params.id))

const pageLoading = ref(false)
const recordDetail = ref(null)
const versions = ref([])
const selectedVersionId = ref(null)
const selectedTemplateId = ref(null)
const report = ref(null)
const previewRawContent = ref('')
const analyzing = ref(false)
const analysisStep = ref(0)
const failMessage = ref('')
const activeEvidence = ref(null)
const rawBoxRef = ref(null)
let stepTimer = null

// -------------------- 问答抽屉状态 --------------------
const chatDrawerVisible = ref(false)
const chatMessages = ref([])
const chatLoading = ref(false)
const sending = ref(false)
const chatInput = ref('')
const pendingQuestion = ref('')
const chatBodyRef = ref(null)

// -------------------- 脱敏预览与生效模型状态 --------------------
const previewDialogVisible = ref(false)
const previewLoading = ref(false)
const modelPreviewInfo = ref(null)

// -------------------- 计算属性 --------------------
const currentVersionObj = computed(() =>
  versions.value.find((v) => versionKeyOf(v) === selectedVersionId.value) || null
)

const displayTitle = computed(() =>
  (report.value && report.value.recordTitle) || (recordDetail.value && recordDetail.value.title) || '智能病历分析'
)

const recordNoText = computed(() =>
  (report.value && report.value.recordNo) || (recordDetail.value && recordDetail.value.recordNo) || ''
)

const displayRawContent = computed(() =>
  report.value ? (report.value.rawContent || '') : (previewRawContent.value || '')
)

const displayStatusTag = computed(() => {
  if (analyzing.value) return 'ANALYZING'
  if (report.value) return report.value.status || 'PENDING_REVIEW'
  if (failMessage.value) return 'FAILED'
  if (recordDetail.value && recordDetail.value.status === 'FAILED' && selectedVersionId.value === recordDetail.value.currentVersionId) {
    return 'FAILED'
  }
  return 'DRAFT'
})

const selectedVersionNoLabel = computed(() => {
  const no = (report.value && report.value.versionNo) ||
    (currentVersionObj.value && currentVersionObj.value.versionNo)
  return no != null ? 'v' + no : (selectedVersionId.value ? '#' + selectedVersionId.value : '-')
})

const chatVersionNoLabel = computed(() => {
  const vId = selectedVersionId.value || (report.value && report.value.versionId)
  const v = versions.value.find((item) => versionKeyOf(item) === vId)
  if (v && v.versionNo != null) return v.versionNo
  if (report.value && report.value.versionId === vId && report.value.versionNo != null) return report.value.versionNo
  return recordDetail.value?.currentVersionNo || '-'
})

const isHistoricalVersion = computed(() =>
  Boolean(
    recordDetail.value &&
    selectedVersionId.value &&
    recordDetail.value.currentVersionId &&
    Number(selectedVersionId.value) !== Number(recordDetail.value.currentVersionId)
  )
)

const analyzeButtonText = computed(() => {
  if (analyzing.value) return '分析中…'
  if (isHistoricalVersion.value) return '历史版本只读'
  if (report.value && report.value.versionId === selectedVersionId.value && report.value.status !== 'SUPERSEDED') {
    return '重新分析'
  }
  if (currentVersionObj.value && currentVersionObj.value.hasReport) return '重新分析'
  return '发起分析'
})

const durationText = computed(() => {
  if (report.value && report.value.durationMs != null) {
    return (Number(report.value.durationMs) / 1000).toFixed(2) + 's'
  }
  return ''
})

const patientBrief = computed(() => {
  const p = report.value?.patient || {}
  const r = recordDetail.value || {}
  const pt = r.patient || {}
  return {
    name: p.name || pt.name || r.patientName || '未知患者',
    gender: p.gender || pt.gender || r.patientGender || '',
    age: p.age ?? pt.age ?? r.patientAge,
    allergyHistory: p.allergyHistory || pt.allergyHistory || r.allergyHistory || '',
    pastHistory: p.pastHistory || pt.pastHistory || r.pastHistory || ''
  }
})

const structured = computed(() => report.value?.structured || {})
const chiefComplaint = computed(() => structured.value.chiefComplaint || {})
const symptoms = computed(() => structured.value.symptoms || [])
const pastHistory = computed(() => structured.value.pastHistory || [])
const allergyItem = computed(() => structured.value.allergyHistory || null)
const indicators = computed(() => structured.value.abnormalIndicators || [])
const diagnoses = computed(() => report.value?.diagnoses || [])
const suggestions = computed(() => report.value?.suggestions || {})

const evidenceItems = computed(() => {
  if (!report.value) return []
  const list = []
  const push = (key, item) => {
    if (item) list.push({ key, item })
  }
  push('cc', structured.value.chiefComplaint)
  symptoms.value.forEach((s, i) => push('sym-' + i, s))
  pastHistory.value.forEach((p, i) => push('past-' + i, p))
  push('alg', structured.value.allergyHistory)
  indicators.value.forEach((ind, i) => push('ind-' + i, ind))
  diagnoses.value.forEach((d, i) => push('diag-' + i, d))
  return list
})

const hasUnmatchedEvidence = computed(() =>
  evidenceItems.value.some((entry) => !isLocated(entry.item))
)

const activeRanges = computed(() => {
  const ranges = []
  for (const entry of evidenceItems.value) {
    if (isLocated(entry.item)) {
      ranges.push({
        startOffset: entry.item.startOffset,
        endOffset: entry.item.endOffset,
        evidenceKey: entry.key
      })
    }
  }
  const act = activeEvidence.value
  if (act && Number.isInteger(act.startOffset) && Number.isInteger(act.endOffset) &&
      act.startOffset >= 0 && act.endOffset > act.startOffset) {
    for (let i = ranges.length - 1; i >= 0; i--) {
      if (ranges[i].evidenceKey === String(act.key)) {
        ranges.splice(i, 1)
      }
    }
    ranges.push({
      startOffset: act.startOffset,
      endOffset: act.endOffset,
      evidenceKey: String(act.key),
      active: true
    })
  }
  return ranges
})

const segments = computed(() =>
  splitHighlightSegments(displayRawContent.value, activeRanges.value)
)

const riskBannerStyle = computed(() => {
  switch (String(report.value?.riskLevel || '').toUpperCase()) {
    case 'HIGH':
      return { backgroundColor: '#fff1f0', borderColor: '#ffa39e', color: '#cf1322' }
    case 'MEDIUM':
      return { backgroundColor: '#fff7e6', borderColor: '#ffd591', color: '#d46b08' }
    case 'LOW':
      return { backgroundColor: '#f6ffed', borderColor: '#b7eb8f', color: '#389e0d' }
    default:
      return { backgroundColor: '#f4f6f9', borderColor: '#dcdfe6', color: '#606266' }
  }
})

const qcScoreClass = computed(() => {
  const score = Number(report.value?.qcSummaryScore)
  if (Number.isNaN(score)) return 'score-mid'
  if (score >= 90) return 'score-high'
  if (score >= 75) return 'score-mid'
  return 'score-low'
})

// -------------------- 工具函数 --------------------
function versionKeyOf(v) {
  return v ? (v.versionId || v.id) : null
}

function versionOptionLabel(v) {
  if (!v) return ''
  const no = v.versionNo
  const isCurrent = recordDetail.value && no === recordDetail.value.currentVersionNo
  const analyzedPart = v.hasReport ? '' : ' (未分析)'
  return `v${no}${isCurrent ? ' (最新)' : ''}${analyzedPart}`
}

function isLocated(item) {
  if (!item || item.matchStatus === 'UNMATCHED') return false
  const s = item.startOffset
  const e = item.endOffset
  const rawLen = displayRawContent.value ? displayRawContent.value.length : 0
  return Number.isInteger(s) && Number.isInteger(e) && s >= 0 && e > s && e <= rawLen
}

function isPositiveAllergy(text) {
  return Boolean(text && text.trim() && !text.includes('无'))
}

function genderLabel(gender) {
  if (gender === 'MALE') return '男'
  if (gender === 'FEMALE') return '女'
  return gender || '未知'
}

function riskLabel(level) {
  switch (String(level || '').toUpperCase()) {
    case 'HIGH': return '高风险（HIGH）'
    case 'MEDIUM': return '中风险（MEDIUM）'
    case 'LOW': return '低风险（LOW）'
    default: return level || '未评估'
  }
}

function confidenceTagType(confidence) {
  switch (String(confidence || '').toUpperCase()) {
    case 'HIGH': return 'danger'
    case 'MEDIUM': return 'warning'
    default: return 'info'
  }
}

function confidenceLabel(confidence) {
  switch (String(confidence || '').toUpperCase()) {
    case 'HIGH': return '高置信'
    case 'MEDIUM': return '中置信'
    default: return '低置信'
  }
}

function isUrgentMedNote(text) {
  const t = String(text || '')
  return t.includes('冲突') || t.includes('严禁') || t.includes('禁用') || t.includes('立即停')
}

// -------------------- 数据加载与交互流程 --------------------
async function initPage() {
  stopStepTimer()
  analyzing.value = false
  pageLoading.value = true
  report.value = null
  failMessage.value = ''
  activeEvidence.value = null
  try {
    const [detail, vList] = await Promise.all([
      getRecordDetail(recordId.value),
      listRecordVersions(recordId.value)
    ])
    recordDetail.value = detail || null
    versions.value = Array.isArray(vList) ? vList : []

    const queryReportId = route.query.reportId ? Number(route.query.reportId) : null
    if (queryReportId) {
      try {
        await loadReportById(queryReportId)
      } catch (err) {
        ElMessage.warning(err.message || '未找到指定报告，已展示当前版本')
        await selectDefaultVersionWithoutReport()
      }
    } else {
      await selectDefaultVersionWithoutReport()
    }
    loadModelPreviewSilently(selectedVersionId.value)

    // B 页面跳转带 autoStart=1 且当前版本无报告时自动发起分析
    if (String(route.query.autoStart || '') === '1' && !report.value && !isHistoricalVersion.value) {
      await handleAnalyze()
    }
  } catch (err) {
    ElMessage.error(err.message || '加载病历基础信息失败，请检查权限或病历是否存在')
  } finally {
    pageLoading.value = false
  }
}

async function selectDefaultVersionWithoutReport() {
  const defaultVid = (recordDetail.value && recordDetail.value.currentVersionId) ||
    (versions.value.length ? versionKeyOf(versions.value[0]) : null)
  selectedVersionId.value = defaultVid
  previewRawContent.value = await resolveVersionRaw(defaultVid)
  report.value = null
  failMessage.value = ''

  if (!defaultVid) return
  let candidates = []
  try {
    const page = await pageReports({ recordId: recordId.value, pageNum: 1, pageSize: 50 })
    candidates = (page?.list || []).filter((r) => r.versionId === defaultVid)
  } catch (e) {
    candidates = []
  }
  const activeCandidate = candidates
    .filter((r) => r.status !== 'SUPERSEDED')
    .sort((a, b) => Number(b.reportId || 0) - Number(a.reportId || 0))[0]
  const fallbackVidReport = currentVersionObj.value?.reportId
  const targetReportId = activeCandidate?.reportId || fallbackVidReport

  if (targetReportId) {
    try {
      await loadReportById(targetReportId)
      return
    } catch (e) {
      // 回退为空态展示原文
    }
  }
  report.value = null
}

async function resolveVersionRaw(vId) {
  if (!vId) return ''
  const v = versions.value.find((item) => versionKeyOf(item) === vId)
  if (v && v.rawContent != null) return v.rawContent
  try {
    const vd = await getVersionDetail(vId)
    return vd?.rawContent || ''
  } catch (e) {
    return ''
  }
}

async function loadReportById(id) {
  const data = await getReportDetail(id)
  if (!data) {
    throw new Error('报告不存在或已被删除')
  }
  report.value = data
  selectedVersionId.value = data.versionId || selectedVersionId.value
  previewRawContent.value = data.rawContent || previewRawContent.value
  activeEvidence.value = null
  failMessage.value = ''
}

async function handleVersionChange(vId) {
  if (!vId) return
  activeEvidence.value = null
  failMessage.value = ''
  report.value = null
  previewRawContent.value = await resolveVersionRaw(vId)

  let candidates = []
  try {
    const page = await pageReports({ recordId: recordId.value, pageNum: 1, pageSize: 50 })
    candidates = (page?.list || []).filter((r) => r.versionId === vId)
  } catch (e) {
    candidates = []
  }
  const nonSuperseded = candidates
    .filter((r) => r.status !== 'SUPERSEDED')
    .sort((a, b) => Number(b.reportId || 0) - Number(a.reportId || 0))[0]
  const anyReport = candidates.sort((a, b) => Number(b.reportId || 0) - Number(a.reportId || 0))[0]
  const versionItem = versions.value.find((item) => versionKeyOf(item) === vId)
  const targetId = nonSuperseded?.reportId || anyReport?.reportId || versionItem?.reportId || null

  loadModelPreviewSilently(vId)
  if (targetId) {
    try {
      await loadReportById(targetId)
    } catch (err) {
      ElMessage.warning(err.message || '加载该版本报告失败')
    }
  }
}

async function switchToLatestVersion() {
  const latestVid = recordDetail.value?.currentVersionId
  if (!latestVid) return
  selectedVersionId.value = latestVid
  await handleVersionChange(latestVid)
}

async function loadModelPreviewSilently(vId) {
  if (!vId) {
    modelPreviewInfo.value = null
    return
  }
  try {
    modelPreviewInfo.value = await previewModelInput(vId, selectedTemplateId.value)
  } catch (e) {
    // 静默降级，不阻塞分析主流程
  }
}

async function openInputPreview() {
  if (!selectedVersionId.value) return
  previewDialogVisible.value = true
  previewLoading.value = true
  try {
    modelPreviewInfo.value = await previewModelInput(selectedVersionId.value, selectedTemplateId.value)
  } catch (err) {
    ElMessage.error(err?.message || '加载脱敏预览失败')
  } finally {
    previewLoading.value = false
  }
}

function isOtherVersionMsg(msg) {
  if (!msg || !msg.versionId || !selectedVersionId.value) return false
  return Number(msg.versionId) !== Number(selectedVersionId.value)
}

function startStepTimer() {
  stopStepTimer()
  analysisStep.value = 0
  stepTimer = setInterval(() => {
    if (analysisStep.value < ANALYZE_STEPS.length - 1) {
      analysisStep.value += 1
    }
  }, 1800)
}

function stopStepTimer() {
  if (stepTimer) {
    clearInterval(stepTimer)
    stepTimer = null
  }
}

async function handleAnalyze() {
  if (analyzing.value) return
  if (!selectedVersionId.value) {
    ElMessage.warning('请先选择要分析的病历版本')
    return
  }
  if (isHistoricalVersion.value) {
    ElMessage.warning('仅支持对病历当前最新版本发起分析，请先切换至最新版本')
    return
  }
  // 保留左侧原文预览内容，供分析中/失败后继续对照
  if (report.value && report.value.versionId === selectedVersionId.value && report.value.rawContent) {
    previewRawContent.value = report.value.rawContent
  } else if (!previewRawContent.value) {
    previewRawContent.value = await resolveVersionRaw(selectedVersionId.value)
  }

  const targetVersionId = selectedVersionId.value
  const buildBody = (confirmed) => {
    const body = { confirmed }
    if (selectedTemplateId.value) body.templateId = selectedTemplateId.value
    return body
  }

  analyzing.value = true
  failMessage.value = ''
  startStepTimer()

  try {
    let result = null
    try {
      result = await triggerAnalysis(targetVersionId, buildBody(false))
    } catch (err) {
      if (err && err.code === 409) {
        const msg = err.message || '该版本已存在分析报告，是否确认重新分析？'
        if (msg.includes('正在分析中')) {
          ElMessage.warning(msg)
          return
        }
        // 已有报告冲突 → 二次确认弹窗
        try {
          await ElMessageBox.confirm(msg, '重复分析确认', {
            confirmButtonText: '确认重新分析',
            cancelButtonText: '取消',
            type: 'warning'
          })
        } catch (cancelAction) {
          // 用户取消，保留原报告展示
          ElMessage.info('已取消本次重新分析')
          return
        }
        // 确认后以 confirmed=true 再次提交
        startStepTimer()
        result = await triggerAnalysis(targetVersionId, buildBody(true))
      } else {
        throw err
      }
    }

    ElMessage.success('智能分析完成')
    await refreshVersionsOnly()
    await loadReportById(result.reportId)
    selectedVersionId.value = targetVersionId
    try {
      recordDetail.value = await getRecordDetail(recordId.value)
    } catch (e) {
      // 静默忽略详情刷新异常
    }
    router.replace({ query: { ...route.query, reportId: result.reportId } }).catch(() => {})
  } catch (err) {
    const msg = (err && err.message) ? err.message : '智能分析失败，请稍后重试'
    failMessage.value = msg
    report.value = null
    ElMessage.error(msg)
    try {
      const fresh = await getRecordDetail(recordId.value)
      if (fresh) recordDetail.value = fresh
    } catch (e) {
      // 忽略状态同步异常
    }
  } finally {
    analyzing.value = false
    stopStepTimer()
  }
}

async function refreshVersionsOnly() {
  try {
    const list = await listRecordVersions(recordId.value)
    if (Array.isArray(list)) versions.value = list
  } catch (e) {
    // 静默处理版本列表刷新
  }
}

function clearFailToReport() {
  failMessage.value = ''
}

// -------------------- 原文定位与高亮联动 --------------------
async function focusEvidence(key, startOffset, endOffset) {
  if (startOffset == null || endOffset == null || startOffset < 0 || endOffset <= startOffset) {
    ElMessage.info('该条目未定位到原文，请人工核实')
    return
  }
  activeEvidence.value = {
    key: String(key),
    startOffset: Number(startOffset),
    endOffset: Number(endOffset)
  }
  await nextTick()
  scrollToEvidenceKey(String(key))
}

function scrollToEvidenceKey(key) {
  const box = rawBoxRef.value
  if (!box) return
  const safeKey = String(key || '').replace(/["\\]/g, '')
  let el = safeKey ? box.querySelector(`[data-evidence-id="${safeKey}"]`) : null
  if (!el) {
    el = box.querySelector('.evidence-mark.active') || box.querySelector('mark.evidence-mark')
  }
  if (el && typeof el.scrollIntoView === 'function') {
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }
}

function handleQuoteClick(key, item) {
  if (isLocated(item)) {
    focusEvidence(key, item.startOffset, item.endOffset)
  }
}

function handleMarkClick(evidenceKey) {
  if (!evidenceKey) return
  const entry = evidenceItems.value.find((e) => e.key === String(evidenceKey))
  if (entry && isLocated(entry.item)) {
    focusEvidence(entry.key, entry.item.startOffset, entry.item.endOffset)
  }
}

// -------------------- 导航与导出 --------------------
function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    router.push('/records')
  }
}

function goReview() {
  if (!report.value || !report.value.reportId) {
    ElMessage.info('请先生成分析报告')
    return
  }
  router.push('/reports/' + report.value.reportId + '/review')
}

async function handleExport() {
  if (!report.value || !report.value.reportId) {
    ElMessage.info('请先生成分析报告')
    return
  }
  try {
    const res = await exportReportMarkdown(report.value.reportId)
    let fileName = `分析报告_${report.value.recordNo || report.value.recordId}_v${report.value.versionNo || ''}.md`
    let content = ''
    if (typeof res === 'string') {
      content = res
    } else if (res && typeof res === 'object') {
      content = res.content || ''
      if (res.fileName) fileName = res.fileName
    }
    if (!content) {
      throw new Error('导出内容为空')
    }
    const blob = new Blob([content], { type: 'text/markdown;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(url)
    ElMessage.success('报告导出成功')
  } catch (err) {
    ElMessage.warning(err?.message || '当前环境暂不支持在线导出，您可使用浏览器打印功能保存报告')
  }
}

// -------------------- AI 问答抽屉 --------------------
function openChatDrawer() {
  chatDrawerVisible.value = true
  loadChats()
}

async function loadChats() {
  if (!recordId.value) return
  chatLoading.value = true
  try {
    const list = await listChats(recordId.value)
    chatMessages.value = Array.isArray(list) ? list : []
    scrollChatToBottom()
  } catch (err) {
    ElMessage.error(err.message || '加载历史对话失败')
  } finally {
    chatLoading.value = false
  }
}

async function handleSendChat(quickText) {
  if (sending.value) return
  const text = (typeof quickText === 'string' ? quickText : chatInput.value || '').trim()
  if (!text) return
  if (text.length > 500) {
    ElMessage.warning('提问内容最长500字')
    return
  }

  sending.value = true
  pendingQuestion.value = text
  chatInput.value = ''
  scrollChatToBottom()

  try {
    await sendChat(recordId.value, {
      versionId: selectedVersionId.value || report.value?.versionId || undefined,
      question: text
    })
    // 发送成功后重新拉取后端持久化列表，确保与数据库完全一致
    const list = await listChats(recordId.value)
    chatMessages.value = Array.isArray(list) ? list : chatMessages.value
  } catch (err) {
    chatInput.value = text
    ElMessage.error(err.message || '发送失败，请稍后重试')
  } finally {
    sending.value = false
    pendingQuestion.value = ''
    scrollChatToBottom()
  }
}

async function handleClearChats() {
  try {
    await ElMessageBox.confirm('确认清空该病历下的全部对话记录？清空后不可恢复。', '清空对话确认', {
      confirmButtonText: '确认清空',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch (e) {
    return
  }
  try {
    await clearChats(recordId.value)
    chatMessages.value = []
    ElMessage.success('已清空对话记录')
  } catch (err) {
    ElMessage.error(err.message || '清空对话失败')
  }
}

function scrollChatToBottom() {
  nextTick(() => {
    const el = chatBodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

// -------------------- 生命周期与路由联动 --------------------
watch(() => route.params.id, (newId, oldId) => {
  if (newId && newId !== oldId) initPage()
})

watch(() => route.query.reportId, (newId) => {
  if (newId && Number(newId) !== report.value?.reportId && !analyzing.value) {
    loadReportById(Number(newId)).catch(() => {})
  }
})

onMounted(() => {
  initPage()
})

onUnmounted(() => {
  stopStepTimer()
})
</script>

<style scoped>
.analysis-page {
  width: 100%;
}

.toolbar-card {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 18px;
  margin-bottom: 12px;
}

.toolbar-left,
.toolbar-badges,
.toolbar-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.record-title-wrap {
  margin: 0 6px;
  max-width: 300px;
}

.record-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-main);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.record-no {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 2px;
}

.version-select {
  width: 180px;
}

.meta-text {
  font-size: 12px;
  color: var(--text-secondary);
}

.analysis-split {
  height: calc(100vh - 215px);
  min-height: 480px;
}

.left-raw-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  padding: 0;
}

.pane-header {
  padding: 14px 18px 10px;
  border-bottom: 1px solid var(--border-color);
}

.pane-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  font-size: 15px;
  color: var(--text-main);
}

.pane-sub-tip {
  margin-left: auto;
  font-size: 12px;
  font-weight: 400;
  color: var(--text-muted);
}

.patient-summary-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 18px;
  background: #fafbfd;
  border-bottom: 1px solid var(--border-color);
  font-size: 13px;
}

.patient-sep {
  margin-left: 10px;
  color: var(--text-secondary);
}

.raw-content-box {
  flex: 1;
  overflow-y: auto;
  padding: 16px 20px;
  white-space: pre-wrap;
  line-height: 1.95;
  font-size: 14px;
  color: var(--text-main);
  word-break: break-word;
  background: #ffffff;
}

.raw-content-box :deep(mark.evidence-mark) {
  background-color: #fff3b0;
  color: inherit;
  border-radius: 4px;
  padding: 1px 2px;
  border: 2px solid transparent;
  cursor: pointer;
  transition: background-color 0.2s ease;
}

.raw-content-box :deep(mark.evidence-mark.active) {
  background-color: #ffd666;
  border: 2px solid #fa8c16;
  animation: evidence-pulse 1.5s ease-in-out infinite;
}

.raw-empty {
  color: var(--text-muted);
  text-align: center;
  padding-top: 60px;
}

.unmatched-notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 14px;
  padding: 8px 12px;
  font-size: 12px;
  color: #595959;
  background: #fafafa;
  border: 1px solid #e8e8e8;
  border-radius: 6px;
}

.legend-bar {
  display: flex;
  gap: 18px;
  padding: 10px 18px;
  border-top: 1px solid var(--border-color);
  font-size: 12px;
  color: var(--text-muted);
  background: #fafbfd;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-color {
  display: inline-block;
  width: 14px;
  height: 14px;
  border-radius: 3px;
}

.legend-color.normal {
  background: #fff3b0;
  border: 1px solid #f0d878;
}

.legend-color.active {
  background: #ffd666;
  border: 2px solid #fa8c16;
}

.right-report-panel {
  background: transparent;
}

.right-report-panel .page-card {
  margin-bottom: 14px;
}

.report-card {
  border: 1px solid rgba(232, 236, 242, 0.8);
}

.risk-banner {
  padding: 12px 14px;
  border-radius: 8px;
  border: 1px solid;
  margin-bottom: 12px;
}

.risk-banner-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.risk-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-weight: 700;
  font-size: 15px;
}

.risk-reason {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-main);
}

.qc-score-badge {
  padding: 4px 12px;
  border-radius: 16px;
  font-size: 13px;
  font-weight: 700;
  cursor: pointer;
  border: 1px solid transparent;
}

.qc-score-badge.score-high {
  background: #f6ffed;
  border-color: #b7eb8f;
  color: #389e0d;
}

.qc-score-badge.score-mid {
  background: #fff7e6;
  border-color: #ffd591;
  color: #d46b08;
}

.qc-score-badge.score-low {
  background: #fff1f0;
  border-color: #ffa39e;
  color: #cf1322;
}

.section-sub-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 6px;
}

.summary-text {
  margin: 0;
  font-size: 14px;
  line-height: 1.8;
  color: var(--text-main);
}

.reviewed-box {
  margin-top: 12px;
  padding: 10px 12px;
  background: #f6ffed;
  border: 1px solid #b7eb8f;
  border-radius: 6px;
  font-size: 13px;
}

.reviewed-line {
  display: flex;
  align-items: center;
  gap: 10px;
}

.reviewed-comment {
  margin-top: 6px;
  color: var(--text-main);
}

.card-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-main);
  padding-left: 9px;
  border-left: 3px solid #1677ff;
}

.card-hint {
  font-size: 12px;
  color: var(--text-muted);
}

.info-block {
  margin-bottom: 14px;
}

.info-block:last-child {
  margin-bottom: 0;
}

.info-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 6px;
}

.evidence-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  line-height: 1.7;
}

.list-line {
  margin-bottom: 4px;
}

.dot {
  color: #1677ff;
  font-weight: bold;
}

.evidence-value {
  font-size: 14px;
  color: var(--text-main);
}

.allergy-value {
  font-weight: 600;
  color: #cf1322;
}

.tag-group {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.clickable-tag {
  cursor: pointer;
}

.unmatched-sym-tag {
  color: #8c8c8c;
  background: #f5f5f5;
  border-style: dashed;
  cursor: not-allowed;
}

.muted-text {
  font-size: 13px;
  color: var(--text-muted);
}

.unmatched-plain {
  font-size: 12px;
  color: #8c8c8c;
  cursor: not-allowed;
}

.diag-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.diag-item {
  padding: 12px 14px;
  background: #fafbfd;
  border: 1px solid var(--border-color);
  border-radius: 8px;
}

.diag-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.diag-name {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-main);
}

.diag-basis {
  margin-top: 6px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-secondary);
}

.evidence-quote-block {
  margin-top: 8px;
  padding: 6px 10px;
  font-size: 12.5px;
  color: #5c6b7f;
  background: #f0f5ff;
  border-left: 3px solid #91caff;
  border-radius: 0 4px 4px 0;
  line-height: 1.6;
}

.evidence-quote-block.clickable {
  cursor: pointer;
}

.evidence-quote-block.clickable:hover {
  background: #e6f4ff;
  color: #0958d9;
}

.diag-footer {
  margin-top: 6px;
  display: flex;
  justify-content: flex-end;
}

.suggest-group {
  margin-bottom: 12px;
}

.suggest-group:last-child {
  margin-bottom: 0;
}

.suggest-sub-title {
  font-size: 13px;
  font-weight: 600;
  color: #1677ff;
  margin-bottom: 6px;
}

.suggest-sub-title.warn {
  color: #d46b08;
}

.suggest-list {
  margin: 0;
  padding-left: 18px;
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--text-main);
}

.suggest-list li {
  margin-bottom: 4px;
}

.med-note-item {
  background: #fff7e6;
  border-left: 3px solid #fa8c16;
  padding: 5px 10px;
  border-radius: 4px;
  list-style: none;
  margin-left: -18px;
  margin-bottom: 6px !important;
  color: #874d00;
}

.med-note-item.urgent {
  background: #fff1f0;
  border-left-color: #cf1322;
  color: #a8071a;
  font-weight: 500;
}

.analyzing-card {
  padding: 28px 26px;
}

.analyzing-header {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 22px;
}

.analyzing-icon {
  font-size: 32px;
  color: #1677ff;
}

.analyzing-title {
  font-size: 17px;
  font-weight: 600;
  color: var(--text-main);
}

.analyzing-sub {
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 4px;
}

.steps-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px 16px;
  background: #f8fafc;
  border-radius: 8px;
  border: 1px solid var(--border-color);
}

.step-item {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13.5px;
  color: var(--text-muted);
  transition: color 0.25s ease;
}

.step-index {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  font-size: 12px;
  background: #e8ecf2;
  color: #5c6b7f;
}

.step-item.active {
  color: #1677ff;
  font-weight: 600;
}

.step-item.active .step-index {
  background: #1677ff;
  color: #fff;
}

.step-item.done {
  color: #389e0d;
}

.step-item.done .step-index {
  background: #f6ffed;
  color: #389e0d;
  border: 1px solid #b7eb8f;
}

.failed-card {
  padding: 20px;
}

.failed-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
}

.failed-tip {
  margin-top: 16px;
  padding: 10px 14px;
  font-size: 12.5px;
  line-height: 1.7;
  color: #5c6b7f;
  background: #f8fafc;
  border-radius: 6px;
  text-align: left;
}

.empty-card {
  padding: 40px 20px;
}

.empty-tip {
  margin-top: 10px;
  font-size: 12px;
  color: var(--text-muted);
}

/* 问答抽屉样式 */
.drawer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding-right: 8px;
}

.drawer-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.drawer-subtitle {
  font-size: 12px;
  color: var(--text-muted);
  margin-top: 4px;
}

.chat-container {
  display: flex;
  flex-direction: column;
  height: 100%;
  gap: 10px;
}

.quick-questions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border-color);
}

.quick-questions .el-button + .el-button {
  margin-left: 0;
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 4px 2px;
  background: #f8fafc;
  border-radius: 8px;
}

.chat-empty-tip {
  padding: 20px 16px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--text-secondary);
}

.chat-msg-row {
  display: flex;
  justify-content: flex-start;
  margin-bottom: 12px;
  padding: 0 10px;
}

.chat-msg-row.user {
  justify-content: flex-end;
}

.chat-bubble {
  max-width: 86%;
  border-radius: 10px;
  padding: 9px 12px;
  font-size: 13.5px;
  line-height: 1.7;
  box-shadow: 0 1px 3px rgba(15, 31, 56, 0.05);
}

.user-bubble {
  background: #1677ff;
  color: #ffffff;
  border-bottom-right-radius: 2px;
}

.ai-bubble {
  background: #ffffff;
  color: var(--text-main);
  border: 1px solid #e8ecf2;
  border-bottom-left-radius: 2px;
}

.bubble-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 11px;
  opacity: 0.8;
  margin-bottom: 4px;
}

.msg-version-badge {
  font-size: 10.5px;
  padding: 0 5px;
  border-radius: 3px;
  background: rgba(0, 0, 0, 0.08);
}

.user-bubble .msg-version-badge {
  background: rgba(255, 255, 255, 0.24);
}

.msg-other-ver-tip {
  font-size: 10.5px;
  padding: 0 5px;
  border-radius: 3px;
  background: #fff7e6;
  color: #d46b08;
}

.chat-msg-row.other-version .chat-bubble {
  opacity: 0.78;
}

.drawer-model-meta {
  font-size: 11.5px;
  color: var(--text-muted);
  margin-top: 2px;
}

.preview-meta-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px 16px;
  font-size: 13px;
  color: var(--text-main);
}

.preview-rule-note {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-secondary);
}

.preview-text-box {
  margin: 0;
  max-height: 380px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  padding: 12px;
  background: #f8fafc;
  border: 1px solid #e8ecf2;
  border-radius: 6px;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--text-main);
}

.bubble-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.thinking-bubble {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary);
  font-size: 13px;
}

.chat-input-area {
  border-top: 1px solid var(--border-color);
  padding-top: 10px;
}

.chat-input-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
  gap: 8px;
}

.chat-disclaimer {
  font-size: 11.5px;
  color: var(--text-muted);
}

.chat-drawer :deep(.el-drawer__body) {
  padding-top: 8px;
}
</style>
