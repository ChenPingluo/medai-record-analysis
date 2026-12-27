# 成员 C 开发任务单：DeepSeek 智能分析、原文溯源与病历问答

> **分支名**：`feat/c-deepseek-analysis`  
> **建议完成时间**：Day 2 ~ Day 6（系统最核心 AI 亮点模块）

---

## 1. 开发前必须阅读
- `AGENTS.md`
- `docs/03-系统架构设计说明书.md`（重点：第 2.2 节三段式事务、第 3 节 `QcEvaluateService` 接口）
- `docs/04-数据库详细设计说明书.md`（重点：`prompt_template`、`analysis_report`、`ai_chat_message`）
- `docs/05-API接口设计说明书.md`（重点：第 4 节全部接口）
- `docs/06-前端页面与交互设计.md` & `docs/prototype/index.html`（智能分析左右对照页 + 高亮算法 + AI 问答抽屉）
- `docs/07-DeepSeek智能分析设计.md` & `prompts/medical-analysis-v1.txt`

---

## 2. 开发范围与精确文件清单

### 2.1 后端文件清单（仅修改以下专属文件）
- **Controller**：
  - `controller/AnalysisController.java`：
    - `POST /api/versions/{versionId}/analyses`（触发分析，含 `confirmed` 防重校验）
    - `GET /api/reports/{reportId}`（查询完整报告详情：原文 + 结构化溯源 + 诊断 + 建议 + 质控列表）
  - `controller/AiChatController.java`：
    - `GET /api/records/{recordId}/chats`、`POST /api/records/{recordId}/chats`、`DELETE /api/records/{recordId}/chats`
  - `controller/PromptTemplateController.java`（类级 `@RequireAdmin`）：
    - `GET /api/prompts`、`PUT /api/prompts/{id}`、`POST /api/prompts/{id}/set-default`
- **Service & 工具**：
  - `common/util/TextMatchUtil.java`（原文三级匹配定位：`EXACT` → `FUZZY` → `UNMATCHED`）
  - `service/DeepSeekClientService.java` & `service/impl/DeepSeekClientServiceImpl.java`（使用 Spring `RestClient` 对接 DeepSeek API + JSON 清洗反序列化 + `deepseek.mock-enabled` 高仿真动态 Mock 模式）
  - `service/AnalysisService.java` & `service/impl/AnalysisServiceImpl.java`
  - `service/AiChatService.java` & `service/impl/AiChatServiceImpl.java`
  - `service/PromptTemplateService.java` & `service/impl/PromptTemplateServiceImpl.java`
- **DTO (`dto/analysis/`, `dto/chat/`, `dto/prompt/`)**：
  - `TriggerAnalysisReq`, `TriggerAnalysisVO`, `AiAnalysisPayload`（含所有嵌套子 DTO，严格对齐 `docs/07-DeepSeek智能分析设计.md`）, `AnalysisReportDetailVO`
  - `SendChatReq`, `ChatMessageVO`
  - `UpdatePromptReq`, `PromptTemplateVO`
- **单元测试**：
  - `src/test/java/com/medai/common/TextMatchUtilTest.java` (UT-05)
  - `src/test/java/com/medai/service/DeepSeekJsonCleanerTest.java` (UT-06)

### 2.2 前端文件清单
- `frontend/src/api/analysis.js`、`api/chat.js`、`api/prompt.js`
- `frontend/src/views/RecordAnalysis.vue`：
  - 顶部版本切换、状态/来源/耗时徽标、【重新分析】（处理 `409` 二次确认）、【AI 病历助手】、【前往质控复核】
  - **左右分栏 (`46% : 54%`)**：左侧基于 `utils/highlight.js` 渲染安全高亮原文；右侧展示高风险预警卡、结构化抽取卡、疑似诊断卡、建议卡；点击右侧任意已匹配证据平滑滚动并聚焦高亮左侧对应原文；未定位条目显示灰色“未定位到原文（请人工核实）”徽章
  - 完善的 `ANALYZING` 加载步骤提示态与 `FAILED` 错误重试态
  - 右侧滑出“AI 病历助手”多轮问答抽屉（含 3 个快捷问题按钮 + 清空历史）
- `frontend/src/views/PromptManage.vue`（管理员查看/编辑模板与设为默认）

---

## 3. 核心约束（铁律）
1. **严禁把 DeepSeek HTTP 请求放进 `@Transactional` 事务内部**！必须严格执行三段式设计：
   - 短事务 A：权限校验 + 检查该版本是否已有有效报告（未传 `confirmed=true` 抛 `409`）+ 乐观更新 `medical_record.status = 'ANALYZING'`（并发抢占失败抛 `409`）。
   - 非事务阶段：调用 DeepSeek API（60s 超时）、清洗 JSON、调用 `TextMatchUtil` 填充全部 `startOffset`/`endOffset`/`matchStatus`。
   - 短事务 B：旧报告置 `SUPERSEDED` → 保存新 `analysis_report` → 调用 `qcEvaluateService.evaluateAndSave(...)` → 更新报告 `qc_summary_score` 与 `medical_record`（`status = 'PENDING_REVIEW'`, `latest_report_id`, `latest_risk_level`）。失败则独立事务置 `medical_record.status = 'FAILED'`。
2. **绝不泄露 API Key**：仅通过 `DeepSeekProperties` 从环境变量读取。
3. **Mock 模式必须“活”起来**：`mock-enabled=true` 时动态从当前 `version.rawContent` 抽取首句/片段作为 `evidenceQuote`，保证任意病历都能真实触发左侧原文高亮！
4. **前端严禁 `v-html` 拼接原文**，必须使用 `utils/highlight.js` 安全渲染。
5. **禁止修改** A/B/D 专属文件及数据库表结构。

---

## 4. 验收完成标准
- [ ] `mvn test` 通过（UT-05、UT-06 全绿），`npm run build` 无报错。
- [ ] 通过 `docs/09-测试方案与测试用例.md` 中的 **FT-07、FT-08、FT-09、FT-10**。
- [ ] 真实 DeepSeek 模式与离线 Mock 模式均可顺畅生成结构化报告并联动高亮原文。
- [ ] 模拟编造的错误引用被安全标记为 `UNMATCHED`，不发生乱高亮或数组越界。
- [ ] 更新 `tasks/STATUS.md`。
