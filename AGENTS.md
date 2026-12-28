# AGENTS.md —— AI 辅助开发总规范（Single Source of Truth）

> **致所有 AI 编程助手（DeepSeek / Cursor / Copilot 等）与项目组成员（A/B/C/D）**：  
> 本文件是整个项目开发的**最高约束规范**。在编写、修改任何一行代码前，必须先遵守本文件及对应设计文档的约定。**严禁自行发明表结构、接口路径、返回格式或破坏他人模块。**

---

## 1. 项目一句话定位

基于 **Spring Boot 3 + Vue 3 + MySQL 8 + DeepSeek API** 的轻量级**智能病历分析与质控系统**（4 人 10 天本科毕业实习项目）。  
核心闭环：**患者与病历版本录入 → DeepSeek 结构化提取与原文溯源 → 病历质控与医生人工复核归档 → 上下文问答与数据统计**。

---

## 2. 技术栈红线（禁止擅自增减中间件）

- **后端**：Java 17、Spring Boot `3.2.5`、MyBatis-Plus `3.5.7`、MySQL 8.0、JWT (`jjwt 0.12.5`)、Apache PDFBox `2.0.31`、Apache POI `5.2.5`、SpringDoc OpenAPI `2.5.0`、Lombok。
- **前端**：Vue `3.4+`、Vite `5+`、Element Plus `2.7+`、Vue Router `4`、Pinia `2`、Axios、ECharts `5`。
- **AI 调用**：使用 Spring 内置 `RestClient`（或 `WebClient`）直接请求 DeepSeek OpenAI 兼容接口（`POST /chat/completions`），**禁止**引入 Spring AI / LangChain4j 等重型或不兼容 SDK。
- **禁止引入**：Spring Cloud、Redis、Kafka、RabbitMQ、Elasticsearch、MongoDB、Docker Compose 集群、本地 Python OCR 服务。

---

## 3. 架构与接口铁律

### 3.1 统一后端包结构（根包名 `com.medai`）
```text
com.medai
├── common/
│   ├── annotation/    # @OperationLog, @RequireAdmin
│   ├── aspect/        # OperationLogAspect (Spring AOP 操作与异常日志)
│   ├── constant/      # 枚举类 (RoleEnum, RecordStatusEnum, RiskLevelEnum 等)
│   ├── context/       # UserContext (ThreadLocal 获取当前登录人)
│   ├── exception/     # BusinessException, GlobalExceptionHandler
│   ├── result/        # Result<T>, PageResult<T>, ErrorCode
│   └── util/          # DesensitizeUtil, HashUtil, JwtUtil, TextMatchUtil
├── config/            # WebMvcConfig, MybatisPlusConfig, DeepSeekProperties, CorsConfig
├── controller/        # 仅做参数校验与路由分发，严禁写业务逻辑与 SQL
├── service/           # 业务接口；impl/ 存放实现类，写操作必须加 @Transactional(rollbackFor = Exception.class)
├── mapper/            # MyBatis-Plus BaseMapper
├── entity/            # 严格一一对应数据库 9 张表
└── dto/               # 按模块子包组织 req/ 和 vo/，严禁直接返回含密码的 Entity
```

### 3.2 统一 API 响应格式（所有接口必须遵守）
```json
{
  "code": 200,
  "message": "操作成功",
  "data": {},
  "requestId": "req-20261227-8f3a1c2b"
}
```
- `requestId` 由公共 `RequestIdFilter` 自动生成并注入 `MDC` 与 `Result`，开发者调用 `Result.ok(data)` / `Result.fail(code, msg)` 即可自动带上 `requestId`。
- 统一状态码：`200` 成功、`400` 参数校验失败、`401` 未登录/Token 过期、`403` 无权限/数据越权、`404` 资源不存在、`409` 状态冲突（如重复分析未确认）、`500` 系统错误、`502` DeepSeek 调用异常、`504` DeepSeek 超时。
- 统一分页响应 `PageResult<T>`：`{ "list": [], "total": 0, "pageNum": 1, "pageSize": 10 }`。
- **下载成功二进制例外**：Excel 导出接口（`GET /api/admin/logs/export`、`GET /api/admin/reports/qc-summary/export`）在成功时直接返回 `.xlsx` 二进制流（`Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`、UTF-8 `Content-Disposition`），并在响应头携带 `X-Request-Id`；文件生成成功后再提交响应头，任何鉴权/参数/业务/系统失败仍统一返回 `Result<T>` JSON。

### 3.3 统一鉴权与数据归属隔离
- **获取当前用户**：统一使用 `UserContext.getUserId()`、`UserContext.getUsername()`、`UserContext.getRole()`、`UserContext.isAdmin()`，禁止私自解析 Header。
- **数据归属铁律**：
  - `ADMIN` 可查看全系统患者、病历、报告、日志，且独占用户管理、Prompt 模板管理、操作日志管理接口。
  - `DOCTOR` 只能操作和查看自己归属的数据（`patient_info.creator_id == currentUserId`、`medical_record.doctor_id == currentUserId`）。越权访问必须抛出 `BusinessException(403, "无权访问该数据")`。
- **医疗隐私与合规铁律**：
  - 列表与详情默认对 `phone`、`idCard` 使用 `DesensitizeUtil` 脱敏。
  - DeepSeek API Key 只能从后端环境变量 `DEEPSEEK_API_KEY` 读取，严禁写死在代码或前端中。
  - 前端分析与复核页面必须常驻免责声明：“AI 分析结果仅供临床辅助参考，不能替代执业医师最终诊断”。

---

## 4. 数据库铁律（唯一真相：`sql/schema.sql`）

1. 系统固定为 **9 张表**：`sys_user`、`sys_operation_log`、`patient_info`、`medical_record`、`medical_record_version`、`prompt_template`、`analysis_report`、`qc_issue`、`ai_chat_message`。
2. **禁止任何成员擅自增删表或修改字段名/类型**。如确需变更，必须由组长在 `sql/schema.sql` 与 `docs/04-数据库详细设计说明书.md` 同步更新并通知全员。
3. **状态字段统一使用大写英文字符串枚举**（如 `DRAFT`、`ANALYZING`、`PENDING_REVIEW`、`REVIEWED`、`FAILED`），禁止混用魔法数字（仅 `status` 启用/禁用、`deleted` 逻辑删除、`is_default` 使用 `TINYINT 0/1`）。
4. **原文字段** `medical_record_version.raw_content` 统一为 `LONGTEXT`；结构化抽取、诊断、建议统一为 `JSON` 字段并配有严格的 Java DTO 契约。

---

## 5. 四人并行开发文件所有权（防 Git 冲突核心边界）

| 成员 | 负责模块 | 独占后端文件范围 | 独占前端文件范围 | 禁止修改范围 |
| :--- | :--- | :--- | :--- | :--- |
| **A** | 系统基础与权限管理 | `Auth*`, `User*`, `Log*`, `Dashboard*` (基础汇总), `Admin*` (总控台/回收站/数据交接/Excel导出), `common/*`, `config/*` | `views/Login.vue`, `views/UserManage.vue`, `views/LogManage.vue`, `views/AdminDashboard.vue`, `views/AdminRecycleBin.vue`, `components/TopUserMenu.vue`, `layout/*`, `stores/auth.js`, `router/*`, `api/admin.js`, `utils/download.js` | B/C/D 专属业务文件（仅按方案协作联动锁与删除保护） |
| **B** | 患者与病历管理 | `Patient*`, `MedicalRecord*`, `RecordVersion*`, `FileParseService*` | `views/PatientManage.vue`, `views/RecordManage.vue`, `views/RecordEdit.vue`, `api/patient.js`, `api/record.js` | `analysis*`, `qc*`, `chat*`, `user*` |
| **C** | DeepSeek 智能分析 | `PromptTemplate*`, `Analysis*` (生成与查询), `DeepSeekClient*`, `EvidenceMatcher*`, `AiChat*` | `views/RecordAnalysis.vue` (左原文+右分析+AI问答), `views/PromptManage.vue`, `api/analysis.js`, `api/chat.js`, `api/prompt.js` | `patient*`, `review*`, `qc*`, `user*` |
| **D** | 病历质控与人工复核 | `QcIssue*`, `QcRuleEngine*`, `Review*`, `ReportHistory*`, `Stats*` | `views/Workbench.vue`, `views/RecordReview.vue`, `views/ReportHistory.vue`, `components/QcPanel.vue`, `api/review.js`, `api/stats.js` | `patient*`, `DeepSeekClient*`, `user*` |

> **跨模块调用约定**：C 在生成分析报告后调用公共接口 `QcEvaluateService.evaluateAndSave(version, report, aiQcItems)`（由 A 在公共工程初始化中声明空接口，D 负责具体实现），确保 C 与 D 可完全并行开发、零阻塞！

---

## 6. AI 编程必做检查清单（每次生成代码后自检）

- [ ] 是否严格遵守了 `docs/04-数据库详细设计说明书.md` 的表名与字段名？
- [ ] 是否严格遵守了 `docs/05-API接口设计说明书.md` 的 URL、HTTP 方法、请求/响应字段名？
- [ ] Controller 是否只做参数接收与 `@Valid` 校验，写操作是否在 Service 层加了 `@Transactional`？
- [ ] 所有涉及患者/病历/报告/质控的接口是否校验了 `UserContext` 归属权？
- [ ] 关键写操作接口是否加了 `@OperationLog(module = "...", action = "...")` 注解？
- [ ] 核心类与方法是否包含清晰的中文 Javadoc 注释（注释率 15%~20%）？
- [ ] 后端 `mvn test-compile` / 前端 `npm run build` 是否均无报错通过？
- [ ] 完成后是否更新了 `tasks/STATUS.md`？
