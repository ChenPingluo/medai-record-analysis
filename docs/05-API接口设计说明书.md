# 基于 Spring Boot + DeepSeek 的智能病历分析系统 —— API 接口设计说明书

> **文档版本**：v1.0  
> **接口风格**：RESTful JSON over HTTP  
> **基础路径**：`/api`（前端 Vite 代理 `/api` → `http://localhost:8080/api`）  
> **契约级别**：前后端独立开发与 AI 编程可直接落地的精确契约

---

## 1. 全局通用规范

### 1.1 请求头规范
- `Content-Type: application/json; charset=UTF-8`（文件上传使用 `multipart/form-data`；§6.4 Excel 导出成功响应直接返回 `.xlsx` 二进制流并携带 `X-Request-Id` 响应头，失败仍返回 JSON `Result<T>`）
- `Authorization: Bearer <jwt_token>`（除 `/api/auth/login` 与 `/api/health` 外所有接口必传）

### 1.2 统一响应体结构 (`Result<T>`)
```json
{
  "code": 200,
  "message": "操作成功",
  "data": {},
  "requestId": "req-20261227-9a4b2c1d"
}
```

### 1.3 统一业务错误码字典
| `code` | 含义 | 典型场景 | 前端统一处理策略 |
| :---: | :--- | :--- | :--- |
| `200` | 成功 | 业务正常返回 | 正常消费 `data` |
| `400` | 参数错误 | `@Valid` 校验失败、非法枚举值、文件格式不支持 | `ElMessage.warning(message)` |
| `401` | 未认证 | 未携带 Token、Token 过期或非法 | 清除本地 Token 并跳转 `/login` |
| `403` | 无权限 | 医生访问管理员接口、越权查看他人患者/病历 | `ElMessage.error(message)` |
| `404` | 资源不存在 | 指定的 `patientId`/`recordId`/`versionId`/`reportId` 不存在 | `ElMessage.error(message)` |
| `409` | 状态冲突 | 同一版本已有分析报告且未传 `confirmed=true`；或正在分析中 (`ANALYZING`) | 业务页弹窗提示确认或刷新 |
| `500` | 系统异常 | 未预期服务端异常 | `ElMessage.error("系统异常，请求ID: " + requestId)` |
| `502` | AI 服务异常 | DeepSeek 返回错误状态码或无法解析为有效 JSON | 提示重试或切换 Mock 演示模式 |
| `504` | AI 服务超时 | DeepSeek 响应超过 60s | 提示分析超时并支持一键重试 |

### 1.4 统一分页请求与响应
- 查询参数：`pageNum`（默认 `1`，最小 `1`）、`pageSize`（默认 `10`，范围 `1~100`）。
- 响应 `data` (`PageResult<T>`)：
```json
{
  "list": [],
  "total": 42,
  "pageNum": 1,
  "pageSize": 10
}
```

---

## 2. 模块 A：认证、用户与日志管理（成员 A）

### 2.1 用户登录
- `POST /api/auth/login`（无需登录）
- **请求体**：
```json
{
  "username": "dr_zhang",
  "password": "123456"
}
```
- **校验**：`username` 非空、`password` 非空；账号被禁用返回 `403`。
- **成功响应**：
```json
{
  "code": 200,
  "message": "登录成功",
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9...",
    "expiresIn": 86400,
    "user": {
      "id": 2,
      "username": "dr_zhang",
      "realName": "张明远",
      "department": "心血管内科",
      "title": "副主任医师",
      "phone": "138****5678",
      "role": "DOCTOR"
    }
  },
  "requestId": "req-001"
}
```

### 2.2 获取当前登录用户信息 / 修改个人资料 / 修改密码
- `GET /api/auth/me`：返回当前用户对象（同登录响应中的 `user`）。
- `PUT /api/auth/profile`：请求 `{ "realName": "张明远", "department": "心血管内科", "title": "主任医师", "phone": "13812345678" }`。
- `PUT /api/auth/password`：请求 `{ "oldPassword": "123456", "newPassword": "newPass123" }`（长度 `6~32`）。

### 2.3 用户管理（仅 `ADMIN`，`@RequireAdmin`）
- `GET /api/users?pageNum=1&pageSize=10&keyword=&department=&status=`：分页查询用户列表（绝不返回 `passwordHash`）。
- `POST /api/users`：新增医生账号。请求 `{ "username", "password", "realName", "department", "title", "phone", "role" }`，用户名重复返回 `409`。
- `PUT /api/users/{id}`：修改用户资料（不含密码）。
- `PATCH /api/users/{id}/status`：启用/禁用账号。请求 `{ "status": 0 }`（禁止禁用当前登录的管理员自己，否则返回 `400`）。
- `POST /api/users/{id}/reset-password`：重置密码为 `123456`。

### 2.4 操作与异常日志查询（仅 `ADMIN`，`@RequireAdmin`）
- `GET /api/logs?pageNum=1&pageSize=10&username=&module=&status=&startTime=&endTime=`
- 响应 `list` 单项字段：`id`, `requestId`, `username`, `module`, `action`, `httpMethod`, `requestUri`, `requestIp`, `status`, `costMs`, `errorMsg`, `createdAt`。

---

## 3. 模块 B：患者档案与病历版本管理（成员 B）

> **权限说明**：所有接口登录可访问；`DOCTOR` 仅能操作自己名下的数据，越权一律返回 `403`；`ADMIN` 可查看全部。

### 3.1 患者档案管理
- `GET /api/patients?pageNum=1&pageSize=10&keyword=`
  - `keyword` 模糊匹配 `name` / `patientNo` / `phone`。
  - 返回 `phone`、`idCard` 自动脱敏（如 `138****8899`），并附带 `recordCount`（名下病历数）。
- `GET /api/patients/{id}`：获取患者详情（编辑回显可附带脱敏提示，支持仅在提交非脱敏值时覆盖）。
- `POST /api/patients`：新建患者。请求：
```json
{
  "name": "王建国",
  "gender": "MALE",
  "age": 62,
  "phone": "13852718899",
  "idCard": "321002196405121234",
  "allergyHistory": "青霉素过敏、阿司匹林不耐受",
  "pastHistory": "高血压病史10年",
  "creatorId": 2
}
```
  - 后端自动生成 `patientNo`（如 `PT` + `yyyyMMdd` + 4位序号）。
  - **归属与代建规则**：`DOCTOR` 本人建档时可省略 `creatorId`（或仅传本人 ID，传他人 ID 返回 `403`）；`ADMIN` 新建患者时**必填** `creatorId` 并按全局锁序校验目标账号为启用状态的 `DOCTOR`（缺失返回 `400`，不存在/非医生/已停用返回 `409: OWNER_UNAVAILABLE`），同时在事务内写入固定格式代建审计日志保留真实操作管理员。
  - 返回 `PatientVO` 额外附带 `creatorRole`（`DOCTOR`/`ADMIN`）与 `creatorStatus`（`1`/`0`），供前端识别历史非医生遗留档案及停用医生档案。
- `PUT /api/patients/{id}`：更新患者档案。
- `DELETE /api/patients/{id}`：软删除患者（若名下存在未删除病历返回 `409: 该患者存在关联病历，无法删除`）。
- `GET /api/patients/{id}/records`：查询该患者的全部历史病历简要列表（按就诊日期倒序）。

### 3.2 病历文件上传解析
- `POST /api/records/parse-file`（`multipart/form-data`，字段名 `file`）
- **限制**：仅允许 `.txt`、`.pdf`、`.docx`，单文件 ≤ 10MB。
- **成功响应**：
```json
{
  "code": 200,
  "message": "解析成功",
  "data": {
    "fileName": "门诊病历.pdf",
    "charCount": 428,
    "extractedText": "主诉：反复胸闷3天...\n现病史：..."
  },
  "requestId": "req-002"
}
```
- 若 PDF 为纯图片扫描件导致 `extractedText` 去除空白后为空，返回 `400: 未提取到有效文字（可能是图片扫描版PDF），请手动粘贴文本或上传文字版文档`。

### 3.3 病历管理与版本控制
- `GET /api/records?pageNum=1&pageSize=10&keyword=&department=&status=&riskLevel=&patientId=`
  - 返回字段：`id`, `recordNo`, `patientId`, `patientName`, `patientGender`, `patientAge`, `doctorId`, `doctorName`, `department`, `visitType`, `visitDate`, `title`, `currentVersionId`, `currentVersionNo`, `latestReportId`, `latestRiskLevel`, `status`, `updatedAt`。
- `POST /api/records`：新建病历（事务内同时创建 `medical_record` 与 `v1` 版 `medical_record_version`）。
  - 请求体：
```json
{
  "patientId": 101,
  "department": "心血管内科",
  "visitType": "EMERGENCY",
  "visitDate": "2026-12-27",
  "title": "反复胸闷伴胸骨后疼痛3天",
  "rawContent": "主诉：反复胸闷...",
  "sourceType": "MANUAL",
  "fileName": null
}
```
  - 响应 `data`：`{ "recordId": 1004, "recordNo": "MR202612270004", "versionId": 2005, "versionNo": 1, "status": "DRAFT" }`。
- `GET /api/records/{id}`：获取病历详情（包含患者基础信息、当前版本原文与元信息、最新报告摘要）。
- `PUT /api/records/{id}`：修改病历并生成新版本。
  - 请求体：`{ "department", "visitType", "visitDate", "title", "rawContent", "sourceType", "fileName", "changeNote", "expectedVersionId", "expectedDepartment", "expectedVisitType", "expectedVisitDate", "expectedTitle" }`（新建病历无需 `expected*` 字段）。
  - **并发编辑冲突规则**：`expectedVersionId` 为**必填正整数**（打开编辑页时的 `currentVersionId`），仅接受 JSON 整数，缺失、小数、字符串或非正整数返回 **`400`**；服务端加行锁后比对 `expectedVersionId` 与数据库 `current_version_id`，同时要求提交打开页面时的 `expectedDepartment` / `expectedVisitType` / `expectedVisitDate` / `expectedTitle` 完整快照（缺项或空值返回 `400`），逐项比对，任一不一致均返回 **`409`**，不创建新版本、不静默覆盖。
  - **版本规则**：计算新 `rawContent` 的 SHA-256，与当前最新版本的 `contentHash` 对比：
    - 若文本发生变化：新增 `version_no = current_version_no + 1` 的版本记录，更新 `medical_record.current_version_id`、`current_version_no`，**显式清空 `latest_report_id = NULL`、`latest_risk_level = NULL`**，将病历状态置回 `DRAFT`，并将该病历下**未归档的 `PENDING_REVIEW` 报告标记为 `SUPERSEDED`**（保留已归档 `REVIEWED` 报告）；
    - 若文本未变化：仅更新标题/科室等元数据，不生成新版本，也不改变当前状态与报告指针。
  - 响应 `data`：`{ "recordId": 1001, "versionId": 2006, "versionNo": 3, "versionCreated": true, "status": "DRAFT" }`。
- `DELETE /api/records/{id}`：软删除病历。
- `GET /api/records/{id}/versions`：获取病历全部历史版本列表（按 `versionNo` 倒序，含每版是否有分析报告及最新报告 ID）。
- `GET /api/versions/{versionId}`：获取指定版本的完整原文与元信息。

---

## 4. 模块 C：DeepSeek 智能分析、原文溯源与病历问答（成员 C）

### 4.1 触发指定病历版本的智能分析
- `POST /api/versions/{versionId}/analyses`
- **请求体**：
```json
{
  "templateId": 1,
  "confirmed": false
}
```
  - `templateId` 可选，为空时自动使用默认启用模板；
  - **仅支持分析病历当前最新版本**：若 `versionId != medical_record.current_version_id`，返回 **`409: 仅支持对病历当前最新版本发起分析，请切换至最新版本`**；分析完成或失败回写均校验 `current_version_id` 与 `ANALYZING` 状态，防止迟到响应覆盖新版本。
  - `confirmed`：默认 `false`。若该 `versionId` 已存在 `PENDING_REVIEW` 或 `REVIEWED` 报告且 `confirmed=false`，返回 **`409: 该版本已存在分析报告，是否确认重新分析？`**，前端弹确认框后带 `confirmed=true` 重新提交。
- **状态变化**：`medical_record.status`: `DRAFT/FAILED/PENDING_REVIEW` → `ANALYZING` → 成功变为 `PENDING_REVIEW`（仅将旧的待复核报告标为 `SUPERSEDED`，保留 `REVIEWED` 归档状态和复核内容）或失败变为 `FAILED`。
- **脱敏预览接口**：`GET /api/versions/{versionId}/model-input-preview?templateId=`（校验归属权），返回即将外发模型的脱敏 User Message、脱敏项明细、生效模型名与配置来源（`TEMPLATE`/`ENV`/`DEFAULT`）。
- **成功响应**：
```json
{
  "code": 200,
  "message": "分析成功",
  "data": {
    "reportId": 3001,
    "recordId": 1001,
    "versionId": 2002,
    "status": "PENDING_REVIEW",
    "riskLevel": "HIGH",
    "qcSummaryScore": 72,
    "summary": "62岁男性，合并高血压、糖尿病...",
    "source": "REAL",
    "modelName": "deepseek-chat",
    "durationMs": 3250
  },
  "requestId": "req-003"
}
```

### 4.2 查询分析报告详情（含原文与质控问题）
- `GET /api/reports/{reportId}`
- **成功响应 `data`**（前端智能分析页 & 复核页共用核心数据）：
```json
{
  "reportId": 3001,
  "recordId": 1001,
  "recordNo": "MR202612270001",
  "recordTitle": "反复胸闷伴胸骨后压榨样疼痛3天",
  "versionId": 2002,
  "versionNo": 2,
  "rawContent": "主诉：反复胸闷伴胸骨后压榨样疼痛3天...",
  "patient": {
    "id": 101,
    "name": "王建国",
    "gender": "MALE",
    "age": 62,
    "allergyHistory": "青霉素过敏、阿司匹林不耐受"
  },
  "source": "REAL",
  "modelName": "deepseek-chat",
  "status": "PENDING_REVIEW",
  "riskLevel": "HIGH",
  "riskReason": "存在典型缺血性胸痛...",
  "summary": "62岁男性...",
  "structured": {
    "chiefComplaint": {
      "value": "反复胸闷伴胸骨后压榨样疼痛3天，加重3小时",
      "evidenceQuote": "反复胸闷伴胸骨后压榨样疼痛3天，加重3小时",
      "startOffset": 3,
      "endOffset": 24,
      "matchStatus": "EXACT"
    },
    "symptoms": [],
    "pastHistory": [],
    "allergyHistory": {},
    "abnormalIndicators": []
  },
  "diagnoses": [
    {
      "name": "急性ST段抬高型心肌梗死（前壁）",
      "confidence": "HIGH",
      "basis": "...",
      "evidenceQuote": "V1-V4导联ST段弓背向上抬高0.2-0.4mV",
      "startOffset": 265,
      "endOffset": 291,
      "matchStatus": "EXACT"
    }
  ],
  "suggestions": {
    "furtherExams": [],
    "medicationNotes": [],
    "followUp": []
  },
  "qcSummaryScore": 72,
  "qcIssues": [
    {
      "id": 4001,
      "ruleCode": "QC_ALLERGY_CONFLICT",
      "issueSource": "RULE",
      "severity": "HIGH",
      "title": "疑似过敏/不耐受药物冲突预警",
      "description": "...",
      "evidenceQuote": "拟予阿司匹林抗血小板",
      "startOffset": 367,
      "endOffset": 377,
      "handleStatus": "OPEN",
      "handleNote": null
    }
  ],
  "revisedStructured": null,
  "doctorComment": null,
  "reviewedByName": null,
  "reviewedAt": null,
  "durationMs": 3250,
  "createdAt": "2026-12-25 08:30:12"
}
```

### 4.3 单病历上下文 AI 问答
- `GET /api/records/{recordId}/chats`：查询当前用户在该病历下的全版本历史问答列表（按时间升序，每条附带 `versionNo` 供前端标注跨版本消息）。
- `POST /api/records/{recordId}/chats`：发送提问。
  - 请求：`{ "versionId": 2002, "question": "该患者使用阿司匹林有哪些风险？" }`（`question` 非空，最长 500 字）。
  - **上下文隔离与脱敏**：注入模型的历史消息严格限定为所选 `versionId`，并与分析共用同一 `ModelInputBuilder`（去除姓名、脱敏自由文本隐私）及 `AiModelConfigResolver`（统一模型优先级）。
  - 响应：`{ "userMessageId": 5003, "assistantMessageId": 5004, "answer": "...", "source": "REAL", "createdAt": "...", "versionId": 2002, "versionNo": 2, "modelName": "deepseek-chat", "modelSource": "TEMPLATE", "modelSourceLabel": "Prompt 模板" }`。
- `DELETE /api/records/{recordId}/chats`：清空当前用户在该病历下的问答记录。

### 4.4 Prompt 模板管理（仅 `ADMIN`，`@RequireAdmin`）
- `GET /api/prompts`：查询所有 Prompt 模板列表。
- `GET /api/prompts/model-config`：查询当前生效模型名称、配置来源（`TEMPLATE`/`ENV`/`DEFAULT`）、环境变量 `DEEPSEEK_MODEL` 与覆盖优先级说明。
- `PUT /api/prompts/{id}`：修改模板名称、提示词内容、模型名、温度参数（`0.0 ~ 1.0`）、启用状态。
- `POST /api/prompts/{id}/set-default`：设为默认模板（事务内将其余模板 `is_default` 置 0）。

---

## 5. 模块 D：病历质控、人工复核、历史报告与统计看板（成员 D）

### 5.1 质控问题查询与处置
- `GET /api/reports/{reportId}/qc-issues`：获取某份报告下的全部质控问题列表（按 `severity` 高→中→低排序）。
- `PATCH /api/qc-issues/{issueId}`：处置单条质控问题。
  - 请求：`{ "handleStatus": "CONFIRMED", "handleNote": "已停用阿司匹林并改用替代方案" }`
  - `handleStatus` 仅允许 `CONFIRMED` / `IGNORED` / `FIXED`。
  - 返回更新后的 `QcIssue` 对象。

### 5.2 医生人工修正与复核归档
- `POST /api/reports/{reportId}/review`
- **请求体**：
```json
{
  "doctorComment": "同意AI关于急性心梗的高危评估，已调整抗血小板用药并启动绿色通道。",
  "revisedStructured": {
    "finalDiagnosis": "急性前壁ST段抬高型心肌梗死",
    "riskLevelOverride": "HIGH",
    "clinicalNotes": "严禁使用阿司匹林与青霉素类药物"
  }
}
```
- **业务规则**：
  - **归档只读与当前版本一致**：仅允许归属病历当前版本（`report.version_id == record.current_version_id`）、为当前最新有效报告（`report.id == record.latest_report_id`）且报告与病历均处于 `PENDING_REVIEW` 的报告提交复核或处置质控项。`SUPERSEDED`、已归档 `REVIEWED` 或历史版本报告一律返回 `409`（防止重复覆盖或旧报告改写新版本状态）。
  - 事务内先对 `medical_record` 加行级排他锁（`FOR UPDATE`），再对 `analysis_report`、`medical_record` 执行带版本/状态条件的 `UPDATE`，并发双提交仅允许一次成功。
  - 若该报告下仍有 `severity = HIGH` 且 `handle_status = OPEN` 的未处理严重质控项，返回 **`409: 尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档`**（体现严谨的医疗质控闭环！）。
  - 事务内更新 `analysis_report`（`status = REVIEWED`, `reviewed_by`, `reviewed_at`, `doctor_comment`, `revised_structured_json`）与 `medical_record`（`status = REVIEWED`, `latest_report_id = reportId`）。
- **响应**：`{ "reportId": 3001, "recordId": 1001, "status": "REVIEWED", "reviewedAt": "2026-12-27 11:30:00" }`。

### 5.3 历史分析报告查询与导出
- `GET /api/reports?pageNum=1&pageSize=10&recordId=&riskLevel=&status=&keyword=`
  - 分页查询历史分析报告（支持按单份病历查看所有历史版本报告，或全局报告台账检索）。
  - 筛选 `status=PENDING_REVIEW` 时，仅返回匹配关联病历当前版本、`latest_report_id` 且病历与报告均为 `PENDING_REVIEW` 的可复核报告，口径与工作台一致。
  - 响应列表包含：`reportId`, `recordId`, `recordNo`, `recordTitle`, `patientName`, `versionNo`, `source`, `riskLevel`, `qcSummaryScore`, `status`, `reviewable`（布尔值，标识当前是否允许进入复核提交）, `durationMs`, `reviewedByName`, `createdAt`。
- `GET /api/reports/{reportId}/export-markdown`
  - 返回纯文本 Markdown 内容（或 JSON 包装 `{ "fileName": "MR202612270001_v2_分析报告.md", "content": "# 智能病历分析报告..." }`），供前端一键触发下载。

### 5.4 工作台与统计看板

- 报告详情、历史列表及统计对缺少原始输出的 MOCK 报告不展示、不汇总预置评分和耗时。此时 `qcSummaryScore`、`durationMs` 为 `null`。报告、风险等级和问题条数仍按实际记录计数。
- 工作台与管理端的 `avgQcScore` 在没有可统计样本时返回 `null`。实际计算得到的 0 分与 100 分均保留。质控评估失败时回滚本次报告，返回 500。
- `GET /api/stats/workbench`
  - 自动按当前用户角色统计：医生仅统计自己负责的病历；管理员统计全系统。
  - **成功响应**：
```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "overview": {
      "totalPatients": 12,
      "totalRecords": 28,
      "draftCount": 4,
      "pendingReviewCount": 6,
      "reviewedCount": 18,
      "highRiskCount": 5,
      "avgQcScore": 86.5
    },
    "riskDistribution": [
      { "riskLevel": "HIGH", "label": "高风险", "count": 5 },
      { "riskLevel": "MEDIUM", "label": "中风险", "count": 11 },
      { "riskLevel": "LOW", "label": "低风险", "count": 8 }
    ],
    "departmentStats": [
      { "department": "心血管内科", "recordCount": 12, "highRiskCount": 3 },
      { "department": "呼吸内科", "recordCount": 9, "highRiskCount": 1 },
      { "department": "消化内科", "recordCount": 7, "highRiskCount": 1 }
    ],
    "dailyTrend": [
      { "date": "2026-12-21", "recordCount": 3, "analysisCount": 2 },
      { "date": "2026-12-22", "recordCount": 4, "analysisCount": 4 }
    ],
    "todoRecords": [
      {
        "recordId": 1001,
        "recordNo": "MR202612270001",
        "title": "反复胸闷伴胸骨后压榨样疼痛3天",
        "patientName": "王建国",
        "department": "心血管内科",
        "status": "PENDING_REVIEW",
        "latestRiskLevel": "HIGH",
        "latestReportId": 3001,
      "updatedAt": "2026-12-25 08:30:12"
    }
  ]
  },
  "requestId": "req-004"
}
```

---

## 6. 模块 Admin：后台管理中心（`/api/admin/**`，仅 `ADMIN`）

> **权限说明**：全部 11 个接口位于 `AdminController`（类级 `@RequireAdmin`）。未登录返回 `401`，已登录非管理员返回 `403`（`"需要管理员权限"`）并记审计日志。  
> **下载成功二进制例外**：§6.4 两个 Excel 导出接口在成功生成 `.xlsx` 字节数组后直接提交二进制响应流并携带 `X-Request-Id`、`Content-Disposition`（UTF-8 `filename*`）、`Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`；任何失败仍返回 `Result<T>` JSON。

### 6.1 管理端总控台
- `GET /api/admin/dashboard`：返回 `Result<AdminDashboardVO>`，含 7 个区块：`systemOverview`、`aiOverview`、`departmentQcStats`、`topQcIssues`、`dailySystemTrend`（固定近 7 日，北京时间）、`doctorWorkload`、`recentFailLogs`（最新 8 条 `FAIL` 日志）。统计口径严格见 [docs/16 §3.1.2](./16-后台管理端设计方案.md)。

### 6.2 数据回收站
- `GET /api/admin/recycle-bin/patients?pageNum=1&pageSize=10&keyword=`：分页查询已逻辑删除患者（`deleted = 1`），`phone`/`idCard` 脱敏。
- `POST /api/admin/recycle-bin/patients/{id}/restore?targetDoctorId=`：按 用户→患者 顺序加锁恢复（不级联恢复病历）。`404` 不存在，`409` 返回 `data: AdminConflictVO`（`ALREADY_RESTORED` / `OWNER_ROLE_CHANGED` / `OWNER_UNAVAILABLE` / `STALE_OWNER`）；仅当原归属账号已非 `DOCTOR` 角色时允许通过 `targetDoctorId` 指定接管启用医生。返回 `Result<RestoreResultVO>`。
- `GET /api/admin/recycle-bin/records?pageNum=1&pageSize=10&keyword=`：分页查询已逻辑删除病历（含 `patientDeleted` 标记）。
- `POST /api/admin/recycle-bin/records/{id}/restore?restorePatient=false&confirmedDoctorId=`：按 用户→患者→病历 顺序加锁恢复。`404` 不存在，`400` 参数非法，`409` 返回 `data: AdminConflictVO`（`conflictType`: `ALREADY_RESTORED` / `ANALYSIS_UNRESOLVED` / `PATIENT_DELETED` / `OWNER_MISMATCH` / `OWNER_ROLE_CHANGED` / `OWNER_UNAVAILABLE` / `STALE_OWNER`）。成功返回 `Result<RestoreResultVO>`（含 `ownerDisabled` 与 `warning` 提醒）。

### 6.3 医生数据交接与非医生遗留患者归属纠正
- `GET /api/admin/users/{id}/ownership-summary`：查询医生名下在用/已删患者与病历数、`analyzingRecordCount`、`ownershipConflictCount`。用户不存在返回 `404`，非 `DOCTOR` 返回 `400`。
- `POST /api/admin/users/{id}/transfer-data`：请求体 `TransferUserDataReq`（`targetUserId`、`reason` 限定 `离职/调岗/停用/其他`、`expectedPatientCount`、`expectedRecordCount`、`confirmCrossDepartment`）。按 用户→患者→病历 主键升序锁定并整批交接。`409` 返回 `data: AdminConflictVO`（`CROSS_DEPARTMENT` / `ANALYZING` / `OWNERSHIP_CONFLICT` / `STALE_PREVIEW`，附 `conflictCount`）。成功返回 `Result<TransferUserDataVO>` 并同事务写入批次摘要审计日志。
- `GET /api/admin/patients/{id}/ownership-summary`：查询在用患者的当前归属账号概要、同归属待同步纠正病历数、非原归属冲突病历数、分析中病历数与已删病历数（不随纠正变更）。不存在返回 `404`，已删除返回 `409: PATIENT_DELETED`。
- `POST /api/admin/patients/{id}/assign-owner`：请求体 `AssignPatientOwnerReq`（`targetDoctorId`、`expectedCurrentOwnerId`、`expectedActiveRecordCount`、`reason` 限定 `历史归属纠正/建档纠正/其他`）。严格按 用户→患者→病历 主键升序加锁，**仅允许纠正非医生账号名下的在用患者**并将同归属在用病历一并原子转移至目标启用医生（不改写历史版本作者、报告复核人与个人问答归属）。`409` 返回 `data: AdminConflictVO`（`PATIENT_DELETED` / `STALE_OWNER` / `OWNER_IS_DOCTOR` / `OWNER_UNAVAILABLE` / `OWNERSHIP_CONFLICT` / `ANALYZING` / `STALE_PREVIEW`）。成功返回 `Result<AssignPatientOwnerVO>` 并同事务写入固定格式审计摘要日志。

### 6.4 Excel 导出（二进制成功响应例外）
- `GET /api/admin/logs/export?username=&module=&status=&startTime=&endTime=`：最多导出最新 5000 条，空结果保留表头，文件名 `operation-logs-yyyyMMdd-HHmmss.xlsx`。
- `GET /api/admin/reports/qc-summary/export`：导出 4 工作表（全院运行概览 / 各科室质控统计 / 医生在管工作量 / 高频质控缺陷汇总），文件名 `qc-admin-summary-yyyyMMdd-HHmmss.xlsx`。
