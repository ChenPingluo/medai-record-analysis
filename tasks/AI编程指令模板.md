# DeepSeek AI 编程直接可用指令模板（开发 / 自检 / 返工）

> **使用说明**：4 位成员在用 DeepSeek（或任意 AI 编程工具）编写各自模块代码时，**不要只说一句“帮我写个病历管理”**，请直接复制下方模板并替换【方括号】内容，可极大避免接口不匹配、乱改表结构、代码风格混乱等问题。

---

## 模板一：公共工程初始化指令（成员 A 在 Day 1 使用）

```text
请严格阅读并遵守项目根目录的 `AGENTS.md`、任务单 `tasks/00-公共工程初始化.md`、以及 `docs/03-系统架构设计说明书.md`、`docs/04-数据库详细设计说明书.md`、`sql/schema.sql`。

现在请你分两步完成公共工程初始化：
第 1 步：先初始化 `backend/` Spring Boot 3.2.5 (Java 17) 后端公共骨架，包含 `pom.xml`、`application.yml`、`common/*`、`config/*`、全部 9 张表的 Entity 和空白 Mapper、`QcEvaluateService` 接口及默认空实现、`PasswordBootstrapRunner` 和 `HealthController`。
第 2 步：再初始化 `frontend/` Vue 3 + Vite + Element Plus 前端公共骨架，包含 `vite.config.js`、`styles/theme.css`、`utils/request.js`、`utils/highlight.js`、`stores/auth.js`、`router/index.js`、`layout/MainLayout.vue` 和公共标签组件。

严格约束：
1. 禁止引入 Redis、Kafka、Spring Cloud、Spring Security 全家桶（只用 spring-security-crypto 的 BCryptPasswordEncoder）。
2. 所有 Entity 字段名与类型必须 100% 对齐 `sql/schema.sql`，状态字段使用大写字符串枚举。
3. 所有代码添加清晰的中文 Javadoc 注释。
完成后告诉我需要执行哪些验证命令来确认前后端骨架启动无误。
```

---

## 模板二：个人模块开发指令（成员 A / B / C / D 通用）

```text
你现在负责智能病历分析系统的【成员 B：患者与病历管理】（请替换为你的角色与模块）。

在编写任何代码之前，请严格以以下文档为唯一真相（Single Source of Truth）：
1. `AGENTS.md`（总规范与文件所有权边界）
2. `tasks/【B-患者与病历管理.md】`（替换为你的任务单文件名）
3. `docs/04-数据库详细设计说明书.md`
4. `docs/05-API接口设计说明书.md`
5. `docs/06-前端页面与交互设计.md` 与 `docs/prototype/index.html`
（如果是成员 C/D，额外加上：`docs/07-DeepSeek智能分析设计.md` 与 `prompts/medical-analysis-v1.txt`）

本次请先完成【请填写具体子任务，建议每次聚焦 1~2 个功能点，例如：患者档案管理后端 Controller/Service/DTO 与单元测试】：

严格约束：
- 禁止修改 `sql/schema.sql` 及其他成员负责的目录和文件。
- 所有接口 URL、HTTP 方法、请求参数、返回 VO 字段名必须 100% 与 `docs/05-API接口设计说明书.md` 一致。
- 统一返回 `Result<T>` 和 `PageResult<T>`，业务异常统一抛 `BusinessException`。
- 统一通过 `UserContext` 获取当前登录人并严格校验数据归属权（医生只能操作本人数据，越权抛 403）。
- 写操作 Controller 标注 `@OperationLog`，多表写 Service 标注 `@Transactional(rollbackFor = Exception.class)`（成员 C 注意：DeepSeek HTTP 调用严禁放进事务内）。
- 前端页面布局与视觉风格严格参照 `docs/prototype/index.html`，按钮加 loading 防连点，原文高亮使用公共 `utils/highlight.js`，严禁 `v-html` 拼接原文。
- 类和核心方法必须写规范的中文 Javadoc 注释（注释率约 15%~20%）。

请先列出你要新增/修改的文件清单并确认无越界修改，再逐文件输出完整代码。
```

---

## 模板三：代码自检与查漏补缺指令（提交代码前必跑）

```text
请对照以下 4 个文件，对我刚刚完成的【模块名称】代码做一次严格的代码审查，列出所有不一致或遗漏项：
1. `AGENTS.md` 第 6 节检查清单
2. `docs/05-API接口设计说明书.md`（逐一核对 URL、HTTP 方法、请求体字段、响应字段、错误码 400/401/403/404/409）
3. `tasks/【你的任务单.md】` 的核心约束与验收标准
4. `docs/09-测试方案与测试用例.md` 中归属本模块的单元测试和功能测试用例

重点排查：
- 是否存在忘记校验医生数据归属权导致越权访问的接口？
- 是否存在敏感字段（密码哈希、未脱敏手机号/身份证、硬编码 API Key）泄露？
- 是否存在 Controller 混入业务逻辑或缺少 `@Valid` / `@OperationLog` / `@Transactional`？
- 是否缺少必要的边界判断（空列表、空字符串、重复提交、并发冲突）？

请按“严重问题 / 一般问题 / 修复建议”输出，并直接给出最小改动修复代码。
```

---

## 模板四：报错与返工修复指令（AI 写错或联调失败时直接复制）

```text
我在运行/联调【具体功能或接口，例如：POST /api/versions/2002/analyses】时遇到问题，需要返工修复。

【现象与报错信息】
（粘贴完整后端异常堆栈、前端控制台报错、或实际返回 JSON）

【预期行为（依据设计文档）】
（引用 `docs/05-API接口设计说明书.md` 或 `docs/07-DeepSeek智能分析设计.md` 中的预期结果）

【修复约束】
1. 只允许修改我负责模块的文件，严禁通过“修改数据库表结构”或“擅自改接口字段名”来绕过报错。
2. 先用 3 句话说明根因，再给出精确修改后的代码片段，并补充 1 个防止复发的单元测试或校验逻辑。
```
