# 成员 D 开发任务单：病历质控、人工复核与工作台统计

> **分支名**：`feat/d-qc-review-stats`  
> **建议完成时间**：Day 2 ~ Day 6

---

## 1. 开发前必须阅读
- `AGENTS.md`
- `docs/03-系统架构设计说明书.md`（重点：第 3 节 `QcEvaluateService` 公共接口契约）
- `docs/04-数据库详细设计说明书.md`（重点：`analysis_report`、`qc_issue`、`medical_record`）
- `docs/05-API接口设计说明书.md`（重点：第 5 节全部接口）
- `docs/06-前端页面与交互设计.md` & `docs/prototype/index.html`（工作台、病历复核页、历史报告页）
- `docs/07-DeepSeek智能分析设计.md`（重点：第 4 节 6 条确定性病历质控规则与扣分公式）

---

## 2. 开发范围与精确文件清单

### 2.1 后端文件清单（仅修改以下专属文件）
- **Controller**：
  - `controller/QcReviewController.java`：
    - `GET /api/reports/{reportId}/qc-issues`
    - `PATCH /api/qc-issues/{issueId}`（处置质控项：`CONFIRMED`/`IGNORED`/`FIXED`）
    - `POST /api/reports/{reportId}/review`（医生人工修正 + 复核归档）
  - `controller/ReportHistoryController.java`：
    - `GET /api/reports`（分页查询历史分析报告台账）
    - `GET /api/reports/{reportId}/export-markdown`（导出规范 Markdown 报告）
  - `controller/StatsController.java`：
    - `GET /api/stats/workbench`（工作台 KPI + 3 大图表数据 + 待办高危列表）
- **Service & 规则引擎**：
  - `service/impl/QcRuleEngine.java`（实现 6 条确定性规则：`QC_CONTENT_TOO_SHORT`、`QC_MISSING_CHIEF_COMPLAINT`、`QC_MISSING_ALLERGY_RECORD`、`QC_MISSING_VITAL_SIGNS`、`QC_ALLERGY_CONFLICT`、`QC_HIGH_RISK_NO_FOLLOWUP`）
  - `service/impl/QcEvaluateServiceImpl.java`（实现公共接口 `QcEvaluateService`，加 `@Primary` 自动替代占位实现：合并规则项与 AI 质控项、去重、定位偏移、持久化 `qc_issue`、计算 `0~100` 质控分）
  - `service/ReviewService.java` & `service/impl/ReviewServiceImpl.java`
  - `service/StatsService.java` & `service/impl/StatsServiceImpl.java`
- **DTO (`dto/qc/`, `dto/review/`, `dto/stats/`)**：
  - `HandleQcIssueReq`, `QcIssueVO`
  - `SubmitReviewReq`, `SubmitReviewVO`, `ReportListQueryReq`, `ReportListItemVO`, `ExportMarkdownVO`
  - `WorkbenchStatsVO`（含 `overview`, `riskDistribution`, `departmentStats`, `dailyTrend`, `todoRecords`）
- **单元测试**：
  - `src/test/java/com/medai/service/QcRuleEngineTest.java` (UT-07，完整覆盖 6 条规则与过敏药物冲突检测)

### 2.2 前端文件清单
- `frontend/src/api/review.js`、`api/stats.js`
- `frontend/src/components/QcPanel.vue`（质控问题列表、严重度/来源标签、原文定位按钮、处置操作与备注输入）
- `frontend/src/views/Workbench.vue`（4 张 KPI 卡片 + 3 个 ECharts 图表：风险环形图/科室柱状图/7日趋势折线图 + 待办与高风险快捷表）
- `frontend/src/views/RecordReview.vue`（左栏复用 `utils/highlight.js` 原文高亮 + 右栏 `QcPanel.vue` + 可折叠人工修正区 + 医生复核意见与归档提交按钮）
- `frontend/src/views/ReportHistory.vue`（历史报告分页筛选、跳转分析/复核、一键下载 Markdown、规范排版打印 PDF）

---

## 3. 核心约束（铁律）
1. **严格校验未处理严重质控缺陷拦截**：调用 `POST /api/reports/{reportId}/review` 时，若该报告下仍有 `severity = 'HIGH'` 且 `handle_status = 'OPEN'` 的记录，必须抛出 `BusinessException(409, "尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档")`。
2. **保留 AI 原始结论不覆盖**：人工修正数据写入 `analysis_report.revised_structured_json`，严禁覆盖 `structured_json`。
3. **归档事务原子性**：`submitReview` 必须加 `@Transactional`，同步更新 `analysis_report`（`status = 'REVIEWED'`）与 `medical_record`（`status = 'REVIEWED'`, `latest_report_id`），且已替代报告（`SUPERSEDED`）不允许复核（抛 `409`）。
4. **统计数据角色隔离**：`GET /api/stats/workbench` 中，医生仅统计 `doctor_id == currentUserId` 的数据，管理员统计全系统；ECharts 图表需监听 `window.resize` 并在组件卸载时 `dispose()` 防内存泄漏。
5. **过敏冲突规则精准定位**：`QC_ALLERGY_CONFLICT` 检出冲突药物时，需准确设置 `evidence_quote` 及 `start_offset`/`end_offset`，以便复核页一键高亮。
6. **禁止修改** A/B/C 专属文件及数据库表结构；写操作接口均需标注 `@OperationLog`。

---

## 4. 验收完成标准
- [ ] `mvn test` 通过（UT-07 全绿），`npm run build` 无报错。
- [ ] 通过 `docs/09-测试方案与测试用例.md` 中的 **FT-11、FT-12、FT-13**。
- [ ] 与成员 C 联调后，每次发起分析自动触发真实 `QcRuleEngine` 并正确生成规则 + AI 合并质控项。
- [ ] 归档后工作台 KPI 与 3 个 ECharts 图表实时更新正确；报告可正常下载 `.md` 与打印 PDF。
- [ ] 更新 `tasks/STATUS.md`。
