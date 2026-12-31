<template>
  <div class="analysis-page" v-loading="pageLoading">
    <!-- 极简单行页头：返回 + 标题 + 版本 + 唯一状态 + 单一主操作 + 低频菜单 -->
    <header class="page-head no-print">
      <div class="head-left">
        <button type="button" class="back-link" aria-label="返回" @click="goBack">
          <el-icon><ArrowLeft /></el-icon>
          <span>返回</span>
        </button>
        <span class="head-sep" aria-hidden="true">/</span>
        <h1 class="head-title" :title="displayTitle">{{ displayTitle }}</h1>
        <el-select
          :model-value="selectedVersionId"
          size="small"
          class="version-select"
          :disabled="analyzing || pageLoading"
          aria-label="病历版本"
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

      <div class="head-right">
        <span class="head-status" :class="statusToneClass">
          <el-icon v-if="report && String(report.riskLevel).toUpperCase() === 'HIGH'" class="status-icon">
            <WarningFilled />
          </el-icon>
          <span>{{ statusSummaryText }}</span>
        </span>

        <button type="button" class="ghost-action" :disabled="pageLoading || loadFailed || !selectedVersionId" @click="openChatDrawer">
          <el-icon><ChatDotRound /></el-icon>
          <span>AI 助手</span>
        </button>

        <el-dropdown trigger="click" @command="handleMoreCommand">
          <button type="button" class="icon-more-btn" aria-label="更多操作" title="更多操作">
            <el-icon><MoreFilled /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item
                v-if="report && !failMessage"
                command="analyze"
                :disabled="analyzing || isHistoricalVersion"
              >
                <el-icon><Refresh /></el-icon>{{ analyzeButtonText }}
              </el-dropdown-item>
              <el-dropdown-item command="preview" :disabled="loadFailed || !selectedVersionId">
                <el-icon><View /></el-icon>脱敏预览
              </el-dropdown-item>
              <el-dropdown-item command="export" :disabled="!report">
                <el-icon><Download /></el-icon>导出报告 (Markdown)
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <el-button
          v-if="report"
          type="primary"
          size="small"
          class="primary-cta"
          :disabled="analyzing"
          @click="goReview"
        >
          去质控复核
        </el-button>
        <el-button
          v-else-if="!loadFailed && !failMessage && !isHistoricalVersion"
          type="primary"
          size="small"
          class="primary-cta"
          :loading="analyzing"
          :disabled="pageLoading || !selectedVersionId"
          @click="handleAnalyze"
        >
          {{ analyzeButtonText }}
        </el-button>
      </div>
    </header>

    <!-- 历史版本 / 已替代提示（单行低噪提示，不占大块面积） -->
    <div v-if="isHistoricalVersion" class="inline-notice is-warn no-print">
      <el-icon><WarningFilled /></el-icon>
      <span>当前查看历史版本 {{ selectedVersionNoLabel }}（只读），仅支持对最新版本发起分析。</span>
      <button type="button" class="notice-link" @click="switchToLatestVersion">切换至最新</button>
    </div>
    <div v-else-if="report && report.status === 'SUPERSEDED'" class="inline-notice no-print">
      <el-icon><InfoFilled /></el-icon>
      <span>该报告已被后续分析替代，当前仅作历史查阅。</span>
    </div>

    <!-- 主体 50:50 双栏工作区（桌面端锁定视口高度，仅两栏各自滚动，无双重滚动条） -->
    <div class="analysis-split" :style="splitStyle">
      <!-- 左栏：章节化临床文档阅读器 -->
      <ClinicalRecordReader
        ref="readerRef"
        :raw-content="displayRawContent"
        :patient="patientBrief"
        :ranges="effectiveHighlightRanges"
        :active-key="activeEvidence?.key || ''"
        :show-all-highlights="showAllHighlights"
        :unmatched-notice="hasUnmatchedEvidence && Boolean(report)"
        @mark-click="handleMarkClick"
        @toggle-all-highlights="showAllHighlights = $event"
        @head-resize="readerHeadHeight = $event"
      />

      <!-- 右栏：渐进式 AI 分析工作区（单层滚动容器 + Tab 分段导航） -->
      <section class="analysis-workspace" aria-label="AI 分析工作区">
        <!-- 1. 分析中 -->
        <div v-if="analyzing" class="workspace-scroll state-center">
          <div class="analyzing-box">
            <div class="analyzing-head">
              <el-icon class="is-loading analyzing-spinner"><Loading /></el-icon>
              <div>
                <div class="state-title">正在分析病历 {{ selectedVersionNoLabel }}</div>
                <div class="state-sub">通常需要数秒至 60 秒，左侧原文仍可阅读</div>
              </div>
            </div>
            <div class="step-list">
              <div
                v-for="(step, idx) in ANALYZE_STEPS"
                :key="idx"
                class="step-row"
                :class="{ active: analysisStep === idx, done: analysisStep > idx }"
              >
                <span class="step-dot">
                  <el-icon v-if="analysisStep > idx"><Check /></el-icon>
                  <template v-else>{{ idx + 1 }}</template>
                </span>
                <span>{{ step }}</span>
              </div>
            </div>
          </div>
        </div>

        <div v-else-if="loadFailed" class="workspace-scroll state-center" role="alert">
          <div class="state-box">
            <div class="state-title">病历或报告加载失败</div>
            <p class="state-sub">暂时无法确认分析结果，请重新加载。</p>
            <el-button type="primary" @click="initPage()">重新加载</el-button>
          </div>
        </div>

        <!-- 2. 分析失败 -->
        <div v-else-if="failMessage" class="workspace-scroll state-center">
          <div class="state-box">
            <el-icon class="state-icon is-danger"><CircleCloseFilled /></el-icon>
            <div class="state-title">智能分析未完成</div>
            <p class="state-sub">{{ failMessage }}</p>
            <div class="state-actions">
              <el-button type="primary" @click="handleAnalyze">重试分析</el-button>
              <el-button text @click="clearFailToReport">返回</el-button>
            </div>
            <p class="state-tip">
              若为密钥或额度异常（502），请联系管理员检查配置；若为超时（504）可直接重试。
            </p>
          </div>
        </div>

        <!-- 3. 报告内容（Tab 渐进式披露） -->
        <template v-else-if="report">
          <nav class="tab-bar no-print" role="tablist" aria-label="分析视图切换">
            <button
              v-for="tab in ANALYSIS_TABS"
              :key="tab.key"
              type="button"
              role="tab"
              class="tab-btn"
              :class="{ active: activeTab === tab.key }"
              :aria-selected="activeTab === tab.key"
              @click="activeTab = tab.key"
            >
              <span>{{ tab.label }}</span>
              <span v-if="tab.count > 0" class="tab-count">{{ tab.count }}</span>
            </button>
          </nav>

          <div ref="workspaceScrollRef" class="workspace-scroll">
            <transition name="tab-fade" mode="out-in">
              <!-- Tab 1：分析概览 -->
              <div v-if="activeTab === 'overview'" key="overview" class="tab-pane">
                <div class="overview-metrics">
                  <button type="button" class="metric-cell is-clickable" @click="goReview">
                    <span class="metric-label">质控评分</span>
                    <span v-if="Number.isFinite(report.qcSummaryScore)" class="metric-val">
                      {{ report.qcSummaryScore }} <span class="metric-denom">/ 100</span>
                    </span>
                    <span v-else class="metric-unknown">暂无评分</span>
                  </button>
                  <button type="button" class="metric-cell is-clickable" @click="goReview">
                    <span class="metric-label">待处理严重项</span>
                    <span v-if="openHighIssueCount != null" class="metric-val" :class="{ 'tone-danger': openHighIssueCount > 0 }">
                      {{ openHighIssueCount }} <span class="metric-denom">项</span>
                    </span>
                    <span v-else class="metric-unknown">暂无数据</span>
                  </button>
                  <button type="button" class="metric-cell is-clickable" @click="activeTab = 'indicators'">
                    <span class="metric-label">异常指标</span>
                    <span v-if="hasIndicatorData" class="metric-val tone-main">
                      {{ indicators.length }} <span class="metric-denom">项</span>
                    </span>
                    <span v-else class="metric-unknown">暂无数据</span>
                  </button>
                </div>

                <!-- 严重风险与安全提醒（始终默认可见，绝不隐藏） -->
                <div v-if="report.riskReason || urgentMedNotes.length" class="risk-callout" :class="riskToneClass">
                  <div class="callout-head">
                    <el-icon>
                      <WarningFilled v-if="isHighRisk" />
                      <CircleCheckFilled v-else-if="String(report.riskLevel).toUpperCase() === 'LOW'" />
                      <InfoFilled v-else />
                    </el-icon>
                    <span>{{ isHighRisk ? '关键风险与安全提醒' : '风险评估说明' }}</span>
                  </div>
                  <p v-if="report.riskReason" class="callout-text">{{ report.riskReason }}</p>
                  <ul v-if="urgentMedNotes.length" class="callout-list">
                    <li v-for="(note, idx) in urgentMedNotes" :key="idx">{{ note }}</li>
                  </ul>
                </div>

                <!-- 病情摘要 -->
                <section class="doc-block">
                  <h2 class="block-title">病情摘要</h2>
                  <p v-if="summaryExpanded || summaryPreview" class="prose-text">
                    {{ summaryExpanded ? report.summary : summaryPreview }}
                  </p>
                  <button
                    v-if="report.summary && summaryPreview !== report.summary"
                    type="button"
                    class="text-nav-link summary-toggle"
                    :aria-expanded="summaryExpanded"
                    @click="summaryExpanded = !summaryExpanded"
                  >
                    {{ summaryExpanded ? '收起完整摘要' : '查看完整摘要' }}
                    <el-icon><ArrowUp v-if="summaryExpanded" /><ArrowDown v-else /></el-icon>
                  </button>
                </section>

                <!-- 按类别和原始顺序提供定位，不推断临床优先级。 -->
                <section v-if="shortcuts.length" class="doc-block">
                  <h2 class="block-title">原文速查</h2>
                  <ul class="lookup-list">
                    <li v-for="entry in visibleShortcuts" :key="entry.key">
                      <button
                        type="button"
                        class="lookup-row"
                        :class="{ 'is-active': activeEvidence?.key === entry.key }"
                        @click="focusEvidence(entry.key, entry.item.startOffset, entry.item.endOffset)"
                      >
                        <span class="lookup-tag">{{ entry.tag }}</span>
                        <span class="lookup-text">{{ entry.text }}</span>
                        <el-icon class="row-locate-icon" aria-label="定位原文"><Location /></el-icon>
                      </button>
                    </li>
                  </ul>
                  <button v-if="shortcuts.length > 3" type="button" class="text-nav-link summary-toggle"
                    :aria-expanded="showAllShortcuts" @click="showAllShortcuts = !showAllShortcuts">
                    {{ showAllShortcuts ? '收起' : '查看全部 ' + shortcuts.length + ' 条原文定位' }}
                  </button>
                </section>

                <!-- 已复核记录 -->
                <section v-if="report.reviewedByName || report.doctorComment" class="reviewed-note">
                  <div class="reviewed-meta">
                    <el-icon><CircleCheckFilled /></el-icon>
                    <span>已完成人工复核</span>
                    <span v-if="report.reviewedByName">· {{ report.reviewedByName }}</span>
                    <span v-if="report.reviewedAt">· {{ report.reviewedAt }}</span>
                  </div>
                  <p v-if="report.doctorComment" class="reviewed-comment">{{ report.doctorComment }}</p>
                </section>

              </div>

              <!-- Tab 2：关键指标与结构化抽取（行级点击直接定位左侧原文） -->
              <div v-else-if="activeTab === 'indicators'" key="indicators" class="tab-pane">
                <section class="doc-block first">
                  <h2 class="block-title">主诉</h2>
                  <button
                    type="button"
                    class="evidence-row"
                    :class="{ 'is-active': activeEvidence?.key === 'cc', 'is-disabled': !isLocated(chiefComplaint) }"
                    :disabled="!isLocated(chiefComplaint)"
                    @click="focusEvidence('cc', chiefComplaint.startOffset, chiefComplaint.endOffset)"
                  >
                    <span class="prose-text">{{ chiefComplaint.value || '未提及' }}</span>
                    <span v-if="isLocated(chiefComplaint)" class="row-locate-icon" aria-hidden="true">
                      <el-icon><Location /></el-icon>
                    </span>
                    <span v-else class="unmatched-inline">未定位</span>
                  </button>
                </section>

                <section class="doc-block">
                  <h2 class="block-title">核心症状</h2>
                  <div v-if="symptoms.length" class="symptom-list">
                    <button
                      v-for="(s, i) in symptoms"
                      :key="i"
                      type="button"
                      class="symptom-item"
                      :class="{ 'is-active': activeEvidence?.key === 'sym-' + i, 'is-disabled': !isLocated(s) }"
                      :disabled="!isLocated(s)"
                      @click="focusEvidence('sym-' + i, s.startOffset, s.endOffset)"
                    >
                      <span>{{ s.value || s.evidenceQuote }}</span>
                      <el-icon v-if="isLocated(s)" class="sym-loc-icon"><Location /></el-icon>
                      <span v-else class="unmatched-inline">未定位</span>
                    </button>
                  </div>
                  <p v-else class="muted-empty">未提取到明确症状条目</p>
                </section>

                <section class="doc-block">
                  <h2 class="block-title">既往史</h2>
                  <div v-if="pastHistory.length" class="stack-rows">
                    <button
                      v-for="(p, i) in pastHistory"
                      :key="i"
                      type="button"
                      class="evidence-row"
                      :class="{ 'is-active': activeEvidence?.key === 'past-' + i, 'is-disabled': !isLocated(p) }"
                      :disabled="!isLocated(p)"
                      @click="focusEvidence('past-' + i, p.startOffset, p.endOffset)"
                    >
                      <span class="prose-text">{{ p.value || p.evidenceQuote }}</span>
                      <span v-if="isLocated(p)" class="row-locate-icon" aria-hidden="true">
                        <el-icon><Location /></el-icon>
                      </span>
                      <span v-else class="unmatched-inline">未定位</span>
                    </button>
                  </div>
                  <p v-else class="muted-empty">{{ patientBrief.pastHistory || '未提及' }}</p>
                </section>

                <section class="doc-block">
                  <h2 class="block-title">过敏史</h2>
                  <button
                    type="button"
                    class="evidence-row"
                    :class="{ 'is-active': activeEvidence?.key === 'alg', 'is-disabled': !(allergyItem && isLocated(allergyItem)) }"
                    :disabled="!(allergyItem && isLocated(allergyItem))"
                    @click="focusEvidence('alg', allergyItem.startOffset, allergyItem.endOffset)"
                  >
                    <span class="prose-text" :class="{ 'tone-danger font-medium': isPositiveAllergy(allergyItem?.value || patientBrief.allergyHistory) }">
                      {{ allergyItem?.value || patientBrief.allergyHistory || '未提及' }}
                    </span>
                    <span v-if="allergyItem && isLocated(allergyItem)" class="row-locate-icon" aria-hidden="true">
                      <el-icon><Location /></el-icon>
                    </span>
                    <span v-else class="unmatched-inline">未定位</span>
                  </button>
                </section>

                <section class="doc-block">
                  <h2 class="block-title">异常指标与阳性体征</h2>
                  <div v-if="indicators.length" class="indicator-table">
                    <div class="ind-header">
                      <span>指标 / 检查</span>
                      <span>数值 / 表现</span>
                      <span>临床意义</span>
                      <span class="ind-loc-col"></span>
                    </div>
                    <div
                      v-for="(row, idx) in indicators"
                      :key="idx"
                      class="ind-row"
                      :class="{
                        'is-clickable': isLocated(row),
                        'is-active': activeEvidence?.key === 'ind-' + idx
                      }"
                      :role="isLocated(row) ? 'button' : undefined"
                      :tabindex="isLocated(row) ? 0 : undefined"
                      @click="isLocated(row) && focusEvidence('ind-' + idx, row.startOffset, row.endOffset)"
                      @keydown.enter.prevent="isLocated(row) && focusEvidence('ind-' + idx, row.startOffset, row.endOffset)"
                      @keydown.space.prevent="isLocated(row) && focusEvidence('ind-' + idx, row.startOffset, row.endOffset)"
                    >
                      <span class="ind-name">{{ row.name }}</span>
                      <span class="ind-val">{{ row.value }}</span>
                      <span class="ind-mean">{{ row.interpretation || '-' }}</span>
                      <span class="ind-loc-col">
                        <el-icon v-if="isLocated(row)" class="row-locate-icon" title="定位原文"><Location /></el-icon>
                        <span v-else class="unmatched-inline">未定位</span>
                      </span>
                    </div>
                  </div>
                  <p v-else class="muted-empty">暂无异常指标记录</p>
                </section>
              </div>

              <!-- Tab 3：诊断参考（渐进展开完整依据与引用） -->
              <div v-else-if="activeTab === 'diagnoses'" key="diagnoses" class="tab-pane">
                <div v-if="diagnoses.length" class="diag-list">
                  <div
                    v-for="(d, i) in diagnoses"
                    :key="i"
                    class="diag-row"
                    :class="{ 'is-expanded': expandedDiagIdx === i }"
                  >
                    <button
                      type="button"
                      class="diag-head-btn"
                      :aria-expanded="expandedDiagIdx === i"
                      @click="toggleDiagnosis(i, d)"
                    >
                      <div class="diag-title-group">
                        <el-icon class="diag-arrow" :class="{ open: expandedDiagIdx === i }"><ArrowRight /></el-icon>
                        <span class="diag-name">{{ d.name }}</span>
                      </div>
                      <span class="diag-conf">
                        <span class="confidence-bars" aria-hidden="true">
                          <i v-for="n in 3" :key="n" :class="{ filled: n <= confidenceLevel(d.confidence) }"></i>
                        </span>
                        AI 置信度 {{ confidenceLabel(d.confidence) }}
                      </span>
                    </button>

                    <p v-if="d.basis" class="diag-basis">{{ d.basis }}</p>

                    <transition name="collapse-fade">
                      <div v-if="expandedDiagIdx === i" class="diag-detail">
                        <div
                          v-if="d.evidenceQuote"
                          class="diag-quote"
                          :class="{ 'is-clickable': isLocated(d) }"
                          @click="handleQuoteClick('diag-' + i, d)"
                        >
                          <span class="quote-label">关联原文</span>
                          <span>「{{ d.evidenceQuote }}」</span>
                        </div>
                        <div v-else class="muted-empty">无原文摘录</div>
                        <div v-if="isLocated(d)" class="diag-loc-bar">
                          <button
                            type="button"
                            class="text-nav-link"
                            @click="focusEvidence('diag-' + i, d.startOffset, d.endOffset)"
                          >
                            <el-icon><Location /></el-icon>
                            <span>在左侧定位高亮</span>
                          </button>
                        </div>
                        <span v-else class="unmatched-inline">未定位到原文，请人工核实</span>
                      </div>
                    </transition>
                  </div>
                </div>
                <p v-else class="muted-empty">暂无疑似诊断建议</p>
              </div>

              <!-- Tab 4：临床辅助建议 -->
              <div v-else-if="activeTab === 'suggestions'" key="suggestions" class="tab-pane">
                <section class="doc-block first">
                  <h2 class="block-title">用药注意事项</h2>
                  <ul v-if="suggestions.medicationNotes && suggestions.medicationNotes.length" class="clean-list">
                    <li
                      v-for="(item, idx) in suggestions.medicationNotes"
                      :key="'med-' + idx"
                      :class="{ 'is-urgent-line': isUrgentMedNote(item) }"
                    >
                      <el-icon v-if="isUrgentMedNote(item)" class="urgent-inline-icon"><WarningFilled /></el-icon>
                      <span>{{ item }}</span>
                    </li>
                  </ul>
                  <p v-else class="muted-empty">暂无用药提醒</p>
                </section>

                <section class="doc-block">
                  <h2 class="block-title">进一步检查建议</h2>
                  <ul v-if="suggestions.furtherExams && suggestions.furtherExams.length" class="clean-list">
                    <li v-for="(item, idx) in suggestions.furtherExams" :key="'exam-' + idx">{{ item }}</li>
                  </ul>
                  <p v-else class="muted-empty">暂无检查建议</p>
                </section>

                <section class="doc-block">
                  <h2 class="block-title">随访与处置建议</h2>
                  <ul v-if="suggestions.followUp && suggestions.followUp.length" class="clean-list">
                    <li v-for="(item, idx) in suggestions.followUp" :key="'follow-' + idx">{{ item }}</li>
                  </ul>
                  <p v-else class="muted-empty">暂无随访建议</p>
                </section>
              </div>
            </transition>
          </div>
        </template>

        <!-- 4. 未分析空态 -->
        <div v-else class="workspace-scroll state-center">
          <div class="state-box">
            <div class="state-title">
              {{ isHistoricalVersion ? '该历史版本尚未生成分析报告' : '尚未生成 AI 分析报告' }}
            </div>
            <p class="state-sub">
              {{ isHistoricalVersion
                ? '仅支持对当前最新版本发起分析，请切换回最新版本后再运行。'
                : '使用右上角的分析按钮，提取病历信息并定位原文证据。' }}
            </p>
          </div>
        </div>
      </section>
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
              基于病历 v{{ chatVersionNoLabel }} · 已自动脱敏姓名、证件与电话
            </div>
          </div>
          <el-button
            link
            type="danger"
            size="small"
            :disabled="!chatMessages.length || sending || chatLoading"
            @click="handleClearChats"
          >清空</el-button>
        </div>
      </template>

      <div class="chat-container">
        <div class="quick-questions">
          <el-button
            v-for="q in QUICK_QUESTIONS"
            :key="q.label"
            size="small"
            text
            :disabled="sending || chatLoading"
            @click="handleSendChat(q.text)"
          >{{ q.label }}</el-button>
        </div>

        <div ref="chatBodyRef" v-loading="chatLoading" class="chat-messages">
          <div v-if="!chatMessages.length && !pendingQuestion" class="chat-empty-tip">
            已加载本版本脱敏病历与患者过敏史，可点击上方问题或直接输入追问。
          </div>

          <div
            v-for="msg in chatMessages"
            :key="msg.id"
            class="chat-msg-row"
            :class="{ user: msg.role === 'user', 'other-version': isOtherVersionMsg(msg) }"
          >
            <div class="chat-bubble" :class="msg.role === 'user' ? 'user-bubble' : 'ai-bubble'">
              <div class="bubble-meta">
                <span>{{ msg.role === 'user' ? '我' : 'AI 助手' }}</span>
                <span v-if="msg.versionNo != null" class="msg-version-badge">v{{ msg.versionNo }}</span>
                <span v-if="isOtherVersionMsg(msg)" class="msg-other-ver-tip">其他版本</span>
              </div>
              <div class="bubble-text">{{ msg.content }}</div>
            </div>
          </div>

          <div v-if="pendingQuestion" class="chat-msg-row user">
            <div class="chat-bubble user-bubble">
              <div class="bubble-meta">我</div>
              <div class="bubble-text">{{ pendingQuestion }}</div>
            </div>
          </div>
          <div v-if="pendingQuestion" class="chat-msg-row">
            <div class="chat-bubble ai-bubble thinking-bubble">
              <el-icon class="is-loading"><Loading /></el-icon>
              <span>正在结合病历思考…</span>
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
            placeholder="针对本份病历提问（Enter 发送，Shift+Enter 换行）"
            @keydown.enter.exact.prevent="handleSendChat()"
          />
          <div class="chat-input-footer">
            <span class="chat-disclaimer">仅供临床辅助参考</span>
            <el-button
              type="primary"
              :loading="sending"
              :disabled="chatLoading || !chatInput.trim()"
              @click="handleSendChat()"
            >发送</el-button>
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- 外发模型脱敏输入预览弹窗 -->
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
        <p v-else-if="!previewLoading" role="alert">当前版本的脱敏预览加载失败，请关闭后重试。</p>
      </div>
      <template #footer>
        <el-button type="primary" @click="previewDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { verifyEvidenceRange } from '../utils/evidenceRange'
import { isRepeatAnalysisConflict } from '../utils/analysisConflict'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import ClinicalRecordReader from '../components/ClinicalRecordReader.vue'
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
  '解析患者档案与病历原文',
  '执行原文证据溯源定位',
  '生成结构化分析与质控评估'
]

const QUICK_QUESTIONS = [
  { label: '排查用药禁忌', text: '请结合该患者过敏史排查当前病历用药禁忌' },
  { label: '总结异常指标', text: '请总结该病历的重点异常指标及临床意义' },
  { label: '起草随访宣教', text: '请为该患者起草一份简明的出院/门诊随访宣教' }
]

const route = useRoute()
const router = useRouter()
// MainLayout 按分析页 URL 创建独立实例，所有在途操作绑定到打开时的病历。
const recordId = Number(route.params.id)
const initialQuery = route.query
let disposed = false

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
const loadFailed = ref(false)
const summaryExpanded = ref(false)
const showAllShortcuts = ref(false)
const activeEvidence = ref(null)
const showAllHighlights = ref(false)
const activeTab = ref('overview')
const expandedDiagIdx = ref(-1)
const readerHeadHeight = ref(0)
const splitStyle = computed(() =>
  readerHeadHeight.value > 0 ? { '--reader-head-height': `${readerHeadHeight.value}px` } : {}
)
const readerRef = ref(null)
const workspaceScrollRef = ref(null)
let stepTimer = null

// 问答抽屉状态
const chatDrawerVisible = ref(false)
const chatMessages = ref([])
const chatLoading = ref(false)
const sending = ref(false)
const chatInput = ref('')
const pendingQuestion = ref('')
const chatBodyRef = ref(null)

// 脱敏预览状态
const previewDialogVisible = ref(false)
const previewLoading = ref(false)
const modelPreviewInfo = ref(null)

// -------------------- 计算属性 --------------------
const currentVersionObj = computed(() =>
  versions.value.find((v) => versionKeyOf(v) === selectedVersionId.value) || null
)

const displayTitle = computed(() =>
  (report.value && report.value.recordTitle) ||
  (recordDetail.value && recordDetail.value.title) ||
  '病历分析详情'
)

const displayRawContent = computed(() =>
  report.value ? (report.value.rawContent || '') : (previewRawContent.value || '')
)

const displayStatusTag = computed(() => {
  if (loadFailed.value) return 'LOAD_FAILED'
  if (analyzing.value) return 'ANALYZING'
  if (failMessage.value) return 'FAILED'
  if (report.value) return report.value.status || 'PENDING_REVIEW'
  if (
    recordDetail.value &&
    recordDetail.value.status === 'FAILED' &&
    selectedVersionId.value === recordDetail.value.currentVersionId
  ) {
    return 'FAILED'
  }
  return 'DRAFT'
})

const selectedVersionNoLabel = computed(() => {
  const no =
    (report.value && report.value.versionNo) ||
    (currentVersionObj.value && currentVersionObj.value.versionNo)
  return no != null ? 'v' + no : (selectedVersionId.value ? '#' + selectedVersionId.value : '-')
})

const chatVersionNoLabel = computed(() => {
  const vId = selectedVersionId.value || (report.value && report.value.versionId)
  const v = versions.value.find((item) => versionKeyOf(item) === vId)
  if (v && v.versionNo != null) return v.versionNo
  if (report.value && report.value.versionId === vId && report.value.versionNo != null) {
    return report.value.versionNo
  }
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
  if (
    report.value &&
    report.value.versionId === selectedVersionId.value &&
    report.value.status !== 'SUPERSEDED'
  ) {
    return '重新分析'
  }
  if (currentVersionObj.value?.hasReport) return '重新分析'
  return '发起分析'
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
const withRange = item => verifyEvidenceRange(item, displayRawContent.value)
const chiefComplaint = computed(() => withRange(structured.value.chiefComplaint) || {})
const symptoms = computed(() => (structured.value.symptoms || []).map(withRange))
const pastHistory = computed(() => (structured.value.pastHistory || []).map(withRange))
const allergyItem = computed(() => withRange(structured.value.allergyHistory) || null)
const hasIndicatorData = computed(() => Array.isArray(structured.value.abnormalIndicators))
const indicators = computed(() => hasIndicatorData.value ? structured.value.abnormalIndicators.map(withRange) : [])
const diagnoses = computed(() => (report.value?.diagnoses || []).map(withRange))
const suggestions = computed(() => report.value?.suggestions || {})
const openHighIssueCount = computed(() => {
  const issues = report.value?.qcIssues
  if (!Array.isArray(issues)) return null
  return issues.filter(i => i.severity === 'HIGH' && i.handleStatus === 'OPEN').length
})

/** 风险依据和安全警示完整保留。摘要仅展示原文连续前缀，避免拼接后改变语义。 */
const summaryPreview = computed(() => {
  const text = report.value?.summary || ''
  if (!text) return '暂无摘要'
  const risk = report.value?.riskReason || ''
  if (risk.trim() === text.trim()) return ''
  const sentences = value => value.match(/[^。！？\n]*[。！？\n]|[^。！？\n]+$/g) || []
  const shown = new Set(sentences(risk).map(s => s.trim()).filter(Boolean))
  const previewLength = risk ? 80 : 120
  let prefix = ''
  for (const sentence of sentences(text)) {
    if (shown.has(sentence.trim())) break
    if (prefix && prefix.length + sentence.length > previewLength) break
    prefix += sentence
  }
  return prefix
})

const isHighRisk = computed(() => String(report.value?.riskLevel || '').toUpperCase() === 'HIGH')

const urgentMedNotes = computed(() => {
  const notes = (suggestions.value.medicationNotes || []).filter(isUrgentMedNote)
  return [...new Set(notes)].filter(note => note.trim() !== report.value?.riskReason?.trim())
})

const statusSummaryText = computed(() => {
  const statusMap = {
    DRAFT: '待分析',
    LOAD_FAILED: '加载失败',
    ANALYZING: '分析中',
    PENDING_REVIEW: '待复核',
    REVIEWED: '已归档',
    FAILED: '分析失败',
    SUPERSEDED: '已替代'
  }
  const s = statusMap[String(displayStatusTag.value).toUpperCase()] || '待处理'
  if (report.value && report.value.riskLevel) {
    return `${riskShortLabel(report.value.riskLevel)} · ${s}`
  }
  return s
})

const statusToneClass = computed(() => {
  const r = String(report.value?.riskLevel || '').toUpperCase()
  if (r === 'HIGH') return 'tone-danger'
  if (r === 'MEDIUM') return 'tone-warn'
  if (displayStatusTag.value === 'REVIEWED') return 'tone-ok'
  return 'tone-muted'
})

const riskToneClass = computed(() => {
  const r = String(report.value?.riskLevel || '').toUpperCase()
  if (r === 'HIGH') return 'tone-danger'
  if (r === 'MEDIUM') return 'tone-warn'
  if (r === 'LOW') return 'tone-ok'
  return 'tone-muted'
})

const ANALYSIS_TABS = computed(() => [
  { key: 'overview', label: '分析概览', count: 0 },
  { key: 'indicators', label: '关键指标', count: indicators.value.length },
  { key: 'diagnoses', label: '诊断参考', count: diagnoses.value.length },
  { key: 'suggestions', label: '临床建议', count: 0 }
])

const shortcuts = computed(() => {
  const rows = []
  function add(key, item, tag, text) {
    if (isLocated(item)) rows.push({ key, item, tag, text })
  }
  const allergy = allergyItem.value
  if (isPositiveAllergy(allergy?.value)) add('alg', allergy, '过敏史', allergy.value)
  diagnoses.value.forEach((d, i) => add('diag-' + i, d, '诊断参考', d.name))
  indicators.value.forEach((ind, i) => add('ind-' + i, ind, '指标', ind.name + '：' + ind.value))
  return rows
})
const visibleShortcuts = computed(() => showAllShortcuts.value ? shortcuts.value : shortcuts.value.slice(0, 3))

watch(report, () => {
  summaryExpanded.value = false
  showAllShortcuts.value = false
  showAllHighlights.value = false
})

const evidenceItems = computed(() => {
  if (!report.value) return []
  const list = []
  const push = (key, item) => {
    if (item) list.push({ key, item })
  }
  if (structured.value.chiefComplaint) push('cc', chiefComplaint.value)
  symptoms.value.forEach((s, i) => push('sym-' + i, s))
  pastHistory.value.forEach((p, i) => push('past-' + i, p))
  push('alg', allergyItem.value)
  indicators.value.forEach((ind, i) => push('ind-' + i, ind))
  diagnoses.value.forEach((d, i) => push('diag-' + i, d))
  return list
})

const hasUnmatchedEvidence = computed(() =>
  evidenceItems.value.some((entry) => !isLocated(entry.item))
)

const effectiveHighlightRanges = computed(() => {
  const ranges = []
  for (const entry of evidenceItems.value) {
    if (isLocated(entry.item)) {
      ranges.push({
        startOffset: entry.item.startOffset,
        endOffset: entry.item.endOffset,
        evidenceKey: entry.key,
        active: activeEvidence.value?.key === entry.key
      })
    }
  }
  return ranges
})

// -------------------- 工具函数 --------------------
function versionKeyOf(v) {
  return v ? (v.versionId || v.id) : null
}

function versionOptionLabel(v) {
  if (!v || v.versionNo == null) return ''
  return `v${v.versionNo}`
}

function isLocated(item) {
  if (!item || item.matchStatus === 'UNMATCHED') return false
  const s = item.startOffset
  const e = item.endOffset
  const rawLen = displayRawContent.value ? displayRawContent.value.length : 0
  return Number.isInteger(s) && Number.isInteger(e) && s >= 0 && e > s && e <= rawLen
}

function isPositiveAllergy(text) {
  const t = String(text || '').trim()
  return Boolean(t && t !== '无' && !t.includes('无明确') && !t.includes('否认') && t !== '未提及')
}

function riskShortLabel(level) {
  switch (String(level || '').toUpperCase()) {
    case 'HIGH': return '高风险'
    case 'MEDIUM': return '中风险'
    case 'LOW': return '低风险'
    default: return '未评估'
  }
}

function confidenceLevel(confidence) {
  return ['LOW', 'MEDIUM', 'HIGH'].indexOf(String(confidence).toUpperCase()) + 1
}

function confidenceLabel(confidence) {
  return ['未提供', '低', '中', '高'][confidenceLevel(confidence)]
}

function isUrgentMedNote(text) {
  const t = String(text || '')
  return t.includes('冲突') || t.includes('严禁') || t.includes('禁用') || t.includes('立即停')
}

// -------------------- 交互控制 --------------------
function handleMoreCommand(cmd) {
  if (cmd === 'analyze') handleAnalyze()
  else if (cmd === 'preview') openInputPreview()
  else if (cmd === 'export') handleExport()
}

function toggleDiagnosis(idx, d) {
  if (expandedDiagIdx.value === idx) {
    expandedDiagIdx.value = -1
    activeEvidence.value = null
    return
  }
  activeEvidence.value = null
  expandedDiagIdx.value = idx
  if (isLocated(d)) {
    focusEvidence('diag-' + idx, d.startOffset, d.endOffset)
  }
}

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
  readerRef.value?.scrollToEvidence(String(key))
}

function handleQuoteClick(key, item) {
  if (isLocated(item)) {
    focusEvidence(key, item.startOffset, item.endOffset)
  }
}

function handleMarkClick(evidenceKey) {
  if (!evidenceKey) return
  if (activeEvidence.value?.key === String(evidenceKey)) {
    activeEvidence.value = null
    return
  }
  const entry = evidenceItems.value.find((e) => e.key === String(evidenceKey))
  if (entry && isLocated(entry.item)) {
    focusEvidence(entry.key, entry.item.startOffset, entry.item.endOffset)
  }
}

// -------------------- 数据加载与分析 --------------------
async function initPage(autoStart = false) {
  if (pageLoading.value) return
  pageLoading.value = true
  loadFailed.value = false
  activeEvidence.value = null
  expandedDiagIdx.value = -1
  activeTab.value = 'overview'
  report.value = null
  recordDetail.value = null
  versions.value = []
  selectedVersionId.value = null
  previewRawContent.value = ''
  try {
    if (!Number.isSafeInteger(recordId) || recordId <= 0) throw new Error('病历编号无效')
    const [detail, vList] = await Promise.all([getRecordDetail(recordId), listRecordVersions(recordId)])
    if (disposed) return
    if (detail?.id !== recordId || !Array.isArray(vList)) {
      throw new Error('病历或版本信息缺失')
    }
    recordDetail.value = detail
    versions.value = vList
    if ('reportId' in initialQuery) {
      const id = Number(initialQuery.reportId)
      if (!Number.isSafeInteger(id) || id <= 0) throw new Error('报告编号无效')
      await loadReportById(id)
    } else {
      selectedVersionId.value = 'versionId' in initialQuery ? Number(initialQuery.versionId) : detail.currentVersionId
      if (!currentVersionObj.value) throw new Error('找不到当前病历版本')
      await loadSelectedVersion()
    }
    if (!disposed && autoStart && !report.value && !isHistoricalVersion.value) {
      pageLoading.value = false
      await handleAnalyze()
    }
  } catch {
    loadFailed.value = true
  } finally {
    pageLoading.value = false
  }
}

/** 报告查询失败不可回退到待分析，否则可能误触重复分析。 */
async function loadSelectedVersion() {
  const id = selectedVersionId.value
  if (!id) throw new Error('缺少病历版本')
  const version = currentVersionObj.value
  previewRawContent.value = await resolveVersionRaw(id)
  let target = version?.reportId || version?.latestReportId
  if (!target && id === recordDetail.value?.currentVersionId) target = recordDetail.value.latestReportId
  if (!target && version?.hasReport !== false) {
    const page = await pageReports({ recordId, pageNum: 1, pageSize: 50 })
    if (!Array.isArray(page?.list)) throw new Error('报告列表缺失')
    const candidates = page.list.filter(r => r.versionId === id).sort((a, b) => b.reportId - a.reportId)
    target = candidates.find(r => r.status !== 'SUPERSEDED')?.reportId || candidates[0]?.reportId
    if (!target && version?.hasReport) throw new Error('未找到该版本报告')
  }
  if (target) await loadReportById(target)
  else if (!previewRawContent.value) throw new Error('未获取到病历原文')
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
  if (data?.reportId !== id || data.recordId !== recordId ||
      !versions.value.some(v => versionKeyOf(v) === data.versionId) ||
      (selectedVersionId.value != null && selectedVersionId.value !== data.versionId)) {
    throw new Error('报告与当前病历或版本不匹配')
  }
  report.value = data
  selectedVersionId.value = data.versionId
  previewRawContent.value = data.rawContent || ''
}

// 版本切换同步地址，刷新或从复核页返回后仍打开选中的版本。
function handleVersionChange(id) {
  const version = versions.value.find(v => versionKeyOf(v) === id)
  if (!version || analyzing.value || pageLoading.value) return
  const target = version.reportId || version.latestReportId
  router.replace({ query: target ? { reportId: target } : { versionId: id } })
}

function switchToLatestVersion() {
  handleVersionChange(recordDetail.value?.currentVersionId)
}

/** 仅在用户打开预览时请求，失败后不能保留上一次的外发文本。 */
async function openInputPreview() {
  if (!selectedVersionId.value || previewLoading.value || loadFailed.value) return
  previewDialogVisible.value = true
  modelPreviewInfo.value = null
  previewLoading.value = true
  try {
    const info = await previewModelInput(selectedVersionId.value, selectedTemplateId.value)
    if (info?.recordId !== recordId || info.versionId !== selectedVersionId.value) {
      throw new Error('预览与当前病历版本不匹配')
    }
    modelPreviewInfo.value = info
  } catch (err) {
    if (!disposed) ElMessage.error(err?.message || '加载脱敏预览失败')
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
    if (analysisStep.value < ANALYZE_STEPS.length - 1) analysisStep.value += 1
  }, 1800)
}

function stopStepTimer() {
  if (stepTimer) {
    clearInterval(stepTimer)
    stepTimer = null
  }
}

async function handleAnalyze() {
  if (disposed || analyzing.value || loadFailed.value) return
  if (!selectedVersionId.value) {
    ElMessage.warning('请先选择要分析的病历版本')
    return
  }
  if (isHistoricalVersion.value) {
    ElMessage.warning('仅支持对病历当前最新版本发起分析，请先切换至最新版本')
    return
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
      if (disposed) return
      if (isRepeatAnalysisConflict(err)) {
        const msg = err.message
        try {
          await ElMessageBox.confirm(msg, '重复分析确认', {
            confirmButtonText: '确认重新分析',
            cancelButtonText: '取消',
            type: 'warning'
          })
        } catch (cancelAction) {
          ElMessage.info('已取消本次重新分析')
          return
        }
        if (disposed) return
        startStepTimer()
        result = await triggerAnalysis(targetVersionId, buildBody(true))
      } else {
        throw err
      }
    }

    if (disposed) return
    if (!result?.reportId) {
      loadFailed.value = true
      report.value = null
      return
    }
    ElMessage.success('智能分析完成')
    // 成功后只读新报告。即使读取失败，刷新和重试也不能重新发送分析请求。
    await router.replace({ query: { reportId: result.reportId } })
  } catch (err) {
    if (disposed) return
    if (err?.code === 409) {
      ElMessage.warning(err.message)
      await initPage()
      return
    }
    failMessage.value = err?.message || '智能分析失败，请稍后重试'
    ElMessage.error(failMessage.value)
  } finally {
    analyzing.value = false
    stopStepTimer()
  }
}

function clearFailToReport() {
  failMessage.value = ''
}

function goBack() {
  if (window.history.length > 1) router.back()
  else router.push('/records')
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
    if (typeof res === 'string') content = res
    else if (res && typeof res === 'object') {
      content = res.content || ''
      if (res.fileName) fileName = res.fileName
    }
    if (!content) throw new Error('导出内容为空')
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
    ElMessage.warning(err?.message || '当前环境暂不支持在线导出，可使用浏览器打印保存')
  }
}

function openChatDrawer() {
  chatDrawerVisible.value = true
  if (!sending.value && !chatLoading.value) loadChats()
}

async function loadChats() {
  if (!recordId) return
  chatLoading.value = true
  try {
    const list = await listChats(recordId)
    chatMessages.value = Array.isArray(list) ? list : []
    scrollChatToBottom()
  } catch (err) {
    ElMessage.error(err.message || '加载历史对话失败')
  } finally {
    chatLoading.value = false
  }
}

async function handleSendChat(quickText) {
  if (disposed || sending.value || chatLoading.value) return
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
    await sendChat(recordId, {
      versionId: selectedVersionId.value || report.value?.versionId || undefined,
      question: text
    })
    if (!disposed) await loadChats()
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
    if (disposed) return
    chatLoading.value = true
    await clearChats(recordId)
    chatMessages.value = []
    ElMessage.success('已清空对话记录')
  } catch (err) {
    ElMessage.error(err.message || '清空对话失败')
  } finally {
    chatLoading.value = false
  }
}

function scrollChatToBottom() {
  nextTick(() => {
    const el = chatBodyRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

watch(activeTab, () => {
  activeEvidence.value = null
  expandedDiagIdx.value = -1
  nextTick(() => {
    if (workspaceScrollRef.value) workspaceScrollRef.value.scrollTop = 0
  })
})

onMounted(() => initPage(initialQuery.autoStart === '1'))
onUnmounted(() => {
  disposed = true
  stopStepTimer()
})
</script>

<style scoped>
.analysis-page {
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
  min-width: 0;
}

.head-left {
  flex: 1;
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
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.version-select {
  width: 72px;
  flex-shrink: 0;
}

.head-status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  white-space: nowrap;
  padding-right: 4px;
}

.status-icon {
  font-size: 14px;
}

.ghost-action {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-family: inherit;
  font-size: var(--font-sm, 13px);
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 10px;
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
  transition: color 0.15s ease, background-color 0.15s ease;
}

.ghost-action:hover {
  color: var(--text-main, #10242d);
  background: #ededed;
}

.icon-more-btn {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  width: 30px;
  height: 30px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease;
}

.icon-more-btn:hover {
  color: var(--text-main, #10242d);
  background: #ededed;
}

.primary-cta {
  height: 30px;
  padding: 0 14px;
}

/* 语义色 */
.tone-danger { color: var(--danger-color, #b83b3b); }
.tone-warn { color: var(--warning-color, #a36718); }
.tone-ok { color: var(--success-color, #1d7d61); }
.tone-muted { color: var(--text-secondary, #4d656d); }
.tone-main { color: var(--text-main, #10242d); }
.font-medium { font-weight: 500; }

/* 单行轻量提示 */
.inline-notice {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  border-radius: 8px;
  background: #eef4f3;
  color: var(--text-secondary, #4d656d);
  font-size: var(--font-xs, 12px);
}

.inline-notice.is-warn {
  background: #fbf5ea;
  color: #8c5c19;
}

.notice-link {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--primary-color, #0d827a);
  font-family: inherit;
  font-size: var(--font-xs, 12px);
  font-weight: 500;
  cursor: pointer;
  margin-left: auto;
}

/* 50:50 双栏 */
.analysis-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  background: var(--card-bg);
  border-radius: var(--card-radius);
  overflow: hidden;
}

/* 右栏分析工作区 */
.analysis-workspace {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border-left: 1px solid var(--border-soft);
  overflow: hidden;
}

.tab-bar {
  flex-shrink: 0;
  height: var(--reader-head-height, 56px);
  box-sizing: border-box;
  display: flex;
  align-items: stretch;
  gap: clamp(18px, 1.8vw, 36px);
  padding: 0 var(--panel-inset);
  border-bottom: 1px solid var(--border-soft, #ededed);
  background: #ffffff;
}

.tab-btn {
  appearance: none;
  position: relative;
  border: none;
  background: transparent;
  color: var(--text-secondary, #4d656d);
  font-family: inherit;
  font-size: var(--font-base, 14px);
  font-weight: 500;
  height: 100%;
  padding: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  transition: color 0.16s ease;
}

.tab-btn:hover {
  color: var(--text-main, #10242d);
}

.tab-btn.active {
  color: var(--primary-color, #0d827a);
  font-weight: 600;
}

.tab-btn.active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -1px;
  height: 2px;
  border-radius: 2px 2px 0 0;
  background: var(--border-focus);
}

.tab-count {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
  font-weight: 400;
  font-variant-numeric: tabular-nums;
}

.tab-btn.active .tab-count {
  color: var(--primary-color, #0d827a);
}

.workspace-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--reading-gap) var(--panel-inset) 32px;
}

.tab-pane {
  overflow-wrap: anywhere;
}

/* 概览指标带 */
.overview-metrics {
  display: grid;
  align-items: stretch;
  padding-bottom: var(--reading-gap);
  margin-bottom: var(--reading-gap);
  border-bottom: 1px solid var(--border-soft, #ededed);
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.metric-cell {
  appearance: none;
  border: none;
  background: transparent;
  padding: 0;
  text-align: left;
  font-family: inherit;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.metric-cell.is-clickable {
  cursor: pointer;
}

.metric-cell.is-clickable:hover .metric-label {
  color: var(--primary-color, #0d827a);
}

.metric-label {
  font-size: 13px;
  color: var(--text-secondary);
  transition: color 0.15s ease;
}

.metric-val {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--font-lg, 20px);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--text-main);
}

.metric-val.tone-danger { color: var(--danger-color); }

.metric-unknown {
  font-size: 15px;
  color: var(--text-secondary);
}

.metric-denom {
  font-size: var(--font-xs, 12px);
  font-weight: 400;
  color: var(--text-muted, #82979d);
}

/* 风险用标题与图标区分等级，完整依据使用常规正文。 */
.risk-callout {
  border-bottom: 1px solid var(--border-soft);
  padding-bottom: var(--reading-gap);
}

.callout-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 8px;
}

.callout-text,
.prose-text,
.clean-list,
.diag-basis,
.reviewed-comment {
  max-width: var(--reading-width);
  margin: 0;
  white-space: pre-wrap;
  font-size: var(--reading-size);
  line-height: 1.8;
  color: var(--reading-color);
}

.callout-list {
  margin: 10px 0 0;
  padding-left: 1.3em;
  list-style: disc;
  font-size: var(--reading-size);
  line-height: 1.8;
  color: var(--reading-color);
}

.callout-list li + li { margin-top: 8px; }
.doc-block { margin-top: var(--reading-gap); }
.doc-block.first { margin-top: 0; }

.block-title {
  margin: 0 0 8px;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main);
}

.prose-text.tone-danger { color: var(--danger-color); }

.lookup-list {
  list-style: none;
  margin: 0;
  padding: 0;
  border-top: 1px solid var(--border-soft);
}

.lookup-row {
  display: grid;
  grid-template-columns: 5em 1fr auto;
  align-items: center;
  gap: 12px;
  width: 100%;
  border: none;
  border-bottom: 1px solid var(--border-soft);
  padding: 10px 4px;
  background: transparent;
  font: inherit;
  color: var(--reading-color);
  text-align: left;
  cursor: pointer;
}

.lookup-row:hover,
.lookup-row.is-active { background: #edf6f5; }

.lookup-tag {
  color: var(--text-secondary);
  font-size: 13px;
}

.lookup-text {
  font-size: var(--reading-size);
  overflow-wrap: anywhere;
}

.reviewed-note {
  margin-top: var(--reading-gap);
  padding: 12px 16px;
  border-radius: 8px;
  background: #f1f8f5;
}

.reviewed-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--success-color);
}

.reviewed-comment { margin-top: 8px; }

.text-nav-link.summary-toggle { margin-top: 8px; }

.text-nav-link {
  appearance: none;
  border: none;
  background: transparent;
  padding: 0;
  color: var(--primary-color, #0d827a);
  font-family: inherit;
  font-size: var(--font-sm, 13px);
  font-weight: 500;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
}

.text-nav-link:hover {
  opacity: 0.78;
}

/* 关键指标行（点击直接定位原文，无重复文字按钮） */
.stack-rows {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.evidence-row {
  appearance: none;
  border: none;
  background: transparent;
  width: calc(100% + 20px);
  padding: 8px 10px;
  margin: 0 -10px;
  border-radius: 8px;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
  transition: background-color 0.16s ease;
}

.evidence-row:hover:not(.is-disabled) {
  background: #f5f9f8;
}

.evidence-row.is-active {
  background: #edf6f5;
}

.evidence-row.is-disabled {
  cursor: default;
}

.row-locate-icon {
  color: var(--text-muted, #82979d);
  opacity: 0.35;
  flex-shrink: 0;
  margin-top: 3px;
  transition: opacity 0.15s ease, color 0.15s ease;
}

.lookup-row .row-locate-icon,
.evidence-row:hover .row-locate-icon,
.evidence-row.is-active .row-locate-icon,
.ind-row:hover .row-locate-icon,
.ind-row.is-active .row-locate-icon {
  opacity: 1;
  color: var(--primary-color, #0d827a);
}

.unmatched-inline {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
  flex-shrink: 0;
}

.symptom-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.symptom-item {
  appearance: none;
  border: none;
  background: transparent;
  color: var(--text-main, #10242d);
  font-family: inherit;
  font-size: var(--reading-size);
  padding: 4px 4px 4px 0;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  transition: border-color 0.15s ease, background-color 0.15s ease, color 0.15s ease;
}

.symptom-item:hover:not(.is-disabled) {
  background: #f1f8f7;
}

.symptom-item.is-active {
  background: var(--primary-light, #e9f5f3);
  color: #0b6d67;
}

.symptom-item.is-disabled {
  cursor: default;
  color: var(--text-muted, #82979d);
}

.sym-loc-icon {
  font-size: 13px;
  color: var(--text-muted, #82979d);
}

/* 极简无边框异常指标表 */
.indicator-table {
  border-top: 1px solid var(--border-color, #dedede);
}

.ind-header,
.ind-row {
  display: grid;
  grid-template-columns: minmax(0, .9fr) minmax(0, 1.1fr) minmax(0, 1.35fr) 44px;
  gap: 12px;
  align-items: center;
  padding: 11px 6px;
  border-bottom: 1px solid var(--border-soft, #ededed);
}

.ind-header {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
  padding: 9px 6px;
}

.ind-row {
  font-size: var(--font-base, 14px);
  transition: background-color 0.15s ease;
}

.ind-row.is-clickable {
  cursor: pointer;
}

.ind-row.is-clickable:hover,
.ind-row.is-clickable:focus-visible {
  background: #f6fafa;
  outline-color: var(--border-focus);
}

.ind-row.is-active {
  background: #edf6f5;
}

.ind-name {
  font-weight: 500;
  color: var(--text-main, #10242d);
}

.ind-val {
  color: var(--text-main, #10242d);
  font-variant-numeric: tabular-nums;
}

.ind-mean {
  font-size: var(--font-sm, 13px);
  color: var(--text-secondary, #4d656d);
}

.ind-loc-col {
  display: flex;
  justify-content: flex-end;
}

/* 诊断参考列表（渐进展开） */
.diag-list {
  border-top: 1px solid var(--border-soft, #ededed);
}

.diag-row {
  padding: 14px 0;
  border-bottom: 1px solid var(--border-soft, #ededed);
}

.diag-head-btn {
  appearance: none;
  border: none;
  background: transparent;
  width: 100%;
  padding: 2px 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  text-align: left;
  font-family: inherit;
  cursor: pointer;
}

.diag-title-group {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.diag-arrow {
  color: var(--text-muted, #82979d);
  transition: transform 0.2s ease;
  flex-shrink: 0;
}

.diag-arrow.open {
  transform: rotate(90deg);
  color: var(--primary-color, #0d827a);
}

.diag-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.diag-conf {
  font-size: 13px;
  font-weight: 500;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #485c79;
}

.confidence-bars {
  display: flex;
  align-items: flex-end;
  gap: 2px;
}

.confidence-bars i { width: 3px; height: 5px; background: #dce1e8; }
.confidence-bars i:nth-child(2) { height: 9px; }
.confidence-bars i:last-child { height: 13px; }
.confidence-bars .filled { background: #536e98; }

.diag-basis { margin: 8px 0 0 22px; }

.diag-detail {
  margin: 12px 0 0 22px;
  padding: 12px 14px;
  border-radius: 8px;
  background: #f8fbfa;
}

.diag-quote {
  font-size: var(--font-sm, 13px);
  line-height: 1.7;
  color: var(--text-main, #10242d);
}

.diag-quote.is-clickable {
  cursor: pointer;
}

.diag-quote.is-clickable:hover {
  color: var(--primary-color, #0d827a);
}

.quote-label {
  color: var(--text-muted, #82979d);
  margin-right: 4px;
}

.diag-loc-bar {
  margin-top: 8px;
}

/* 临床建议列表 */
.clean-list { padding-left: 18px; max-width: none; }

.clean-list li {
  margin-bottom: 8px;
}

.clean-list li.is-urgent-line {
  list-style: none;
  margin-left: -18px;
  padding: 0;
  border-radius: 6px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.urgent-inline-icon {
  margin-top: 4px;
  flex-shrink: 0;
  color: var(--danger-color);
}

.muted-empty {
  margin: 0;
  font-size: var(--font-sm, 13px);
  color: var(--text-muted, #82979d);
}

/* 状态态（分析中/失败/空态） */
.state-center {
  display: flex;
  align-items: center;
  justify-content: center;
}

.state-box,
.analyzing-box {
  max-width: 420px;
  width: 100%;
  text-align: center;
}

.analyzing-box {
  text-align: left;
}

.analyzing-head {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 20px;
}

.analyzing-spinner {
  font-size: 28px;
  color: var(--primary-color, #0d827a);
}

.state-icon {
  font-size: 36px;
  margin-bottom: 12px;
}

.state-icon.is-danger {
  color: var(--danger-color, #b83b3b);
}

.state-title {
  font-size: var(--font-md, 16px);
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.state-sub {
  margin: 8px 0 0;
  font-size: var(--font-sm, 13px);
  line-height: 1.7;
  color: var(--text-secondary, #4d656d);
}

.state-actions {
  margin-top: 20px;
  display: flex;
  justify-content: center;
  gap: 10px;
}

.state-tip {
  margin: 16px 0 0;
  font-size: var(--font-xs, 12px);
  line-height: 1.6;
  color: var(--text-muted, #82979d);
}

.step-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  border-radius: 10px;
  background: #f8fbfa;
}

.step-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: var(--font-sm, 13px);
  color: var(--text-muted, #82979d);
}

.step-row.active {
  color: var(--primary-color, #0d827a);
  font-weight: 500;
}

.step-row.done {
  color: var(--success-color, #1d7d61);
}

.step-dot {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #e5eceb;
  color: var(--text-secondary, #4d656d);
  font-size: var(--font-xs, 12px);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.step-row.active .step-dot {
  background: var(--primary-color, #0d827a);
  color: #ffffff;
}

.step-row.done .step-dot {
  background: #e7f6f0;
  color: var(--success-color, #1d7d61);
}

/* 轻量过渡动效（180ms） */
.tab-fade-enter-active,
.tab-fade-leave-active,
.collapse-fade-enter-active,
.collapse-fade-leave-active {
  transition: opacity 0.18s ease, transform 0.18s ease;
}

.tab-fade-enter-from,
.tab-fade-leave-to,
.collapse-fade-enter-from,
.collapse-fade-leave-to {
  opacity: 0;
  transform: translateY(4px);
}

/* 抽屉与弹窗 */
.drawer-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding-right: 8px;
}

.drawer-title {
  font-size: var(--font-md, 16px);
  font-weight: 600;
  color: var(--text-main, #10242d);
}

.drawer-subtitle {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
  margin-top: 3px;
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
  padding-bottom: 10px;
  border-bottom: 1px solid var(--border-soft, #ededed);
}

.quick-questions .el-button + .el-button {
  margin-left: 0;
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 6px 4px;
  background: #f8fbfa;
  border-radius: 8px;
}

.chat-empty-tip {
  padding: 20px 16px;
  font-size: var(--font-sm, 13px);
  line-height: 1.75;
  color: var(--text-secondary, #4d656d);
}

.chat-msg-row {
  display: flex;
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
  font-size: var(--font-base, 14px);
  line-height: 1.7;
}

.user-bubble {
  background: #0f2c33;
  color: #ffffff;
}

.ai-bubble {
  background: #ffffff;
  color: var(--text-main, #10242d);
}

.bubble-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--font-xs, 12px);
  opacity: 0.78;
  margin-bottom: 4px;
}

.msg-version-badge {
  font-family: var(--font-mono);
  font-size: var(--font-xs, 12px);
}

.msg-other-ver-tip {
  color: var(--warning-color, #a36718);
}

.bubble-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.thinking-bubble {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary, #4d656d);
  font-size: var(--font-sm, 13px);
}

.chat-input-area {
  border-top: 1px solid var(--border-soft, #ededed);
  padding-top: 10px;
}

.chat-input-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.chat-disclaimer {
  font-size: var(--font-xs, 12px);
  color: var(--text-muted, #82979d);
}

.preview-meta-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px 16px;
  font-size: var(--font-sm, 13px);
  color: var(--text-main, #10242d);
}

.preview-rule-note {
  margin-top: 6px;
  font-size: var(--font-xs, 12px);
  color: var(--text-secondary, #4d656d);
}

.preview-text-box {
  margin: 0;
  max-height: 380px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  padding: 12px;
  background: #f8fbfa;
  border-radius: 8px;
  font-family: var(--font-mono);
  font-size: var(--font-xs, 12px);
  line-height: 1.65;
}

@media (max-width: 992px) {
  .analysis-workspace {
    border-left: none;
    border-top: 1px solid var(--border-soft);
  }
  .analysis-split {
    grid-template-columns: 1fr;
    height: auto;
  }
  .head-title {
    max-width: 240px;
  }
  .ind-header,
  .ind-row {
    grid-template-columns: 88px 1fr 1fr 32px;
  }
}
</style>
