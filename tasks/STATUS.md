# 项目进度与并行协作状态看板（STATUS.md）

> **使用规则**：每天 17:00 合入 `main` 分支前，每位成员更新自己负责条目的状态图标与备注。  
> 状态图例：`⬜ 未开始` ｜ `🔄 进行中` ｜ `✅ 已完成(已自测)` ｜ `⚠️ 阻塞(需协助)`  
> **本次汇总更新**：2026-12-27（多智能体按 A/B/C/D 严格文件所有权并行开发 + 组长统一集成验收）

---

## 1. 总体里程碑进度

| 阶段 | 时间 | 负责 | 状态 | 备注 |
| :--- | :--- | :---: | :---: | :--- |
| 前期设计文档、SQL、原型、Prompt、任务单 | Day 0 | 全员 | ✅ | 已全部定稿归档至 `docs/`、`sql/`、`prompts/`、`tasks/` |
| 任务 00：公共工程初始化（后端+前端骨架） | Day 1 | A | ✅ | 后端 9 表 Entity/Mapper、`Result`/`PageResult`/统一异常/`requestId`/JWT 拦截/AOP/`TextMatchUtil`/`QcEvaluateService` 契约就绪；前端路由/Axios/高亮工具/主布局就绪 |
| 模块并行开发（A / B / C / D） | Day 2–6 | 全员 | ✅ | 四模块严格按 `AGENTS.md` 文件边界并行开发，无越界改动 `sql/`、`pom.xml`、实体与公共契约；统一合并编译一次通过 |
| 全链路联调、交叉测试与 Bug 清零 | Day 7–8 | 全员 | ✅ | UT-01~07 共 40 用例 100% 通过；FT-01~14 + 附加用例 15/15 通过；UI 11 页面 10/10 场景通过；P0/P1 缺陷清零，联调问题全部闭环（见 §3） |
| 打包部署验证、过程文档与答辩 PPT | Day 9–10 | 全员 | ✅ | 胖包 `med-ai-backend-1.0.0.jar` 与前端 `npm run build` 验证通过；MOCK 与 REAL（含错误 Key 回滚）双模式演练完成；实测数据回填 `docs/09`，截图归档 `docs/test-screenshots/`（答辩 PPT 可直接取图制作） |

---

## 2. 分成员任务明细跟踪

### 成员 A：系统基础与权限管理 (`feat/a-auth-system`)
| 子任务 | 对应验收 | 状态 | 更新日期 | 备注 |
| :--- | :--- | :---: | :---: | :--- |
| 00 公共工程初始化（前后端骨架 + 9表Entity + 公共契约） | 启动无报错 | ✅ | 2026-12-27 | 编译与容器启动验证通过 |
| 登录认证、JWT 拦截器、个人资料与改密码 | FT-01, UT-02 | ✅ | 2026-12-27 | `PLAIN:` 初始密码启动自动升级 BCrypt；个人资料脱敏手机号不覆盖原值；FT-01 通过 |
| 管理员用户管理（增删改查/启停/重置密码） | FT-02 | ✅ | 2026-12-27 | 重名 409、自禁 400、禁用登录 403、重置密码可用；FT-02 通过 |
| Spring AOP 操作与异常日志切面 + 日志查询页 | FT-14, UT-01 | ✅ | 2026-12-27 | UT-01 5/5 通过；补充未走 AOP 的 403 越权审计落库；FT-14 通过 |

### 成员 B：患者与病历管理 (`feat/b-patient-record`)
| 子任务 | 对应验收 | 状态 | 更新日期 | 备注 |
| :--- | :--- | :---: | :---: | :--- |
| 患者档案 CRUD + 隐私脱敏 + 历史病历抽屉 | FT-03, FT-04 | ✅ | 2026-12-27 | 脱敏回显防覆盖、关联病历删除 409 保护、跨医生 403 隔离；FT-03/FT-04 通过 |
| 病历文件上传解析（TXT/PDF/DOCX） | UT-03 | ✅ | 2026-12-27 | PDFBox 2.0.31 + POI 5.2.5；UTF-8/GBK 回退；空白扫描 PDF/.exe/超 10MB 精确提示；UT-03 9/9 通过 |
| 病历分页筛选、录入编辑与多版本管理（SHA-256去重） | FT-05, FT-06, UT-04 | ✅ | 2026-12-27 | SHA-256 未变仅改元数据不建版本；修改原文生成 v2；UT-04 3/3、FT-05/FT-06 通过 |
| 病历历史版本抽屉预览与归属隔离验证 | FT-04, FT-05 | ✅ | 2026-12-27 | v1/v2 原文完整回溯，`latestReportId`/风险标签同步 |

### 成员 C：DeepSeek 智能分析 (`feat/c-deepseek-analysis`)
| 子任务 | 对应验收 | 状态 | 更新日期 | 备注 |
| :--- | :--- | :---: | :---: | :--- |
| DeepSeekClient（RestClient + 超时 + JSON清洗 + 动态Mock） | UT-06, FT-10 | ✅ | 2026-12-27 | 超时映射 504、调用异常映射 502、无 Key 直接 502；动态 Mock 基于原文真实子串溯源；UT-06 5/5、FT-10 通过 |
| Prompt 模板管理（管理员） | 接口联调 | ✅ | 2026-12-27 | 类级 `@RequireAdmin`；查询/编辑/设默认接口验证通过 |
| 三段式分析接口 + `TextMatchUtil` 三级原文溯源算法 | UT-05, FT-07, FT-08 | ✅ | 2026-12-27 | 短事务包裹非事务 HTTP 调用；409 二次确认与 `SUPERSEDED` 替代；UT-05 5/5、FT-07/FT-08 通过 |
| 智能分析页（左原文高亮 + 右结构化卡片 + 失败重试态） | FT-07 | ✅ | 2026-12-27 | 点击「📍 溯源」橙框聚焦（`mark.active=1`）实测通过；常驻医疗免责声明 |
| 单病历上下文多轮 AI 问答（后端 + 前端抽屉） | FT-09 | ✅ | 2026-12-27 | 最近 10 条上下文、用户/助手消息落库、归属隔离；修正 Mock 提取字段前缀匹配问题后回复准确干净；FT-09 通过 |

### 成员 D：病历质控与人工复核 (`feat/d-qc-review-stats`)
| 子任务 | 对应验收 | 状态 | 更新日期 | 备注 |
| :--- | :--- | :---: | :---: | :--- |
| `QcRuleEngine` 6 条确定性规则 + `QcEvaluateServiceImpl` | UT-07 | ✅ | 2026-12-27 | 6 规则编码与扣分公式精确实现，`@Service @Primary` 替换兜底 Bean；UT-07 9/9 通过 |
| 质控问题列表与处置 + 复核页（高危未处置拦截 + 人工修正归档） | FT-11, FT-12 | ✅ | 2026-12-27 | HIGH OPEN 409 拦截文案与 `docs/05` 逐字一致；归档保留 AI 原结论，人工修正单独落库；浏览器全流程实测通过 |
| 历史报告台账 + Markdown 导出 + 打印 PDF | 接口联调 | ✅ | 2026-12-27 | 台账分页筛选、Markdown 导出接口与前端按钮验证通过 |
| 医生工作台 + ECharts 3 大图表（风险/科室/7日趋势） | FT-13 | ✅ | 2026-12-27 | 风险分布、科室统计、近 7 日趋势图渲染正常；归档后统计实时联动（待复核 -1、已归档 +1） |

---

## 3. 每日阻塞与联调问题记录

| 日期 | 提出人 | 问题描述 | 负责人 | 解决状态 |
| :--- | :---: | :--- | :---: | :---: |
| 2026-12-27 | 联调（组长） | `JwtAuthInterceptor` 构造器直接注入 `ObjectMapper`，而 `WebMvcConfig`（含 Jackson Customizer 的 `WebMvcConfigurer`）依赖拦截器，形成容器启动循环依赖 | 组长 | ✅ 已解决：`ObjectMapper` 改 `@Lazy` 延迟注入，未启用 `allow-circular-references` |
| 2026-12-27 | 联调（组长） | `WebMvcConfig.FlexibleLocalDateTimeDeserializer` 未覆写 `handledType()`，`Jackson2ObjectMapperBuilder.deserializers` 抛 `Unknown handled type` 导致启动失败 | 组长 | ✅ 已解决：显式覆写 `handledType()` 返回 `LocalDateTime.class` |
| 2026-12-27 | 组长统一跑 `mvn test` | UT-01 发现 `DesensitizeUtil.maskIdCard` 对 1~8 位非标准短串脱敏后长度与输入不一致（`"1234"`→`"1*4"`，2 位串甚至原样返回） | A / 组长 | ✅ 已解决：所有分支改为等长星号填充（`len>=3` 首尾保留、`len==2` 末位打 `*`），UT-01 5/5 通过 |
| 2026-12-27 | 联调（FT-14） | `OperationLogServiceImpl` 对 `pageSize > 100` 直接回退默认 10 条，请求 200 条只返回 10 条导致 FT-14 误判日志不足；同时 403 越权请求未落 `sys_operation_log` | 组长 | ✅ 已解决：`pageSize` 改为 `Math.min(pageSize, 100)` 封顶；`GlobalExceptionHandler` 对未被 AOP 标记覆盖的 403 补写审计日志（请求属性去重防双写） |
| 2026-12-27 | 联调（UI 深度测试） | Mock AI 问答中 `extractLineValue` 模糊 `contains("过敏史")` 先匹配到 system prompt 要求行（`1) 回答结合...过敏史...`），且气泡纯文本渲染露出 `**` 星号 | C / 组长 | ✅ 已解决：改为两轮匹配（先严格行首 `字段名：` 再兜底），Mock 回复去除 Markdown 符号，浏览器复测回答精准干净 |
| 2026-12-27 | 联调（启动时序） | 重置 `init_data.sql` 后 Tomcat 端口先于 `PasswordBootstrapRunner`（`ApplicationRunner`）开放约 80ms，脚本过早登录会遇 `PLAIN:` 未转 BCrypt | 组长 | ✅ 已规避：脚本与部署说明中要求等待 `PasswordBootstrapRunner` 完成日志（或确认 DB 为 `$2a$` 前缀）后再跑自动化测试；正常启动不影响用户后续访问 |
| 2026-12-27 | 审阅报告（`docs/11`） | 修复 F01～F10：版本一致性与行锁并发保护（新草稿清空旧指针/统计只认当前有效报告/历史报告与归档报告只读 409/禁止分析历史版本 409）、模型脱敏输入构造器与发送预览、严格 `riskLevel` 校验（非法 502）、统一模型覆盖优先级与来源展示、问答历史按 `versionId` 隔离并标注 `versionNo`、停用账号旧 JWT 即时失效（401）、ECharts 按需引入与 Vite 分包优化 | 全员 | ✅ 已修复并通过 51/51 单测、前端构建与独立库实测回归（R01~R08 含并发双提交 200/409、§4.1 SQL 零行）；真实 DeepSeek API（R09）待配置可用 Key 后复验 |
| 2026-12-27 | 回归复审（`docs/12`） | 修复 N01（编辑请求增加 `expectedVersionId` 乐观并发基准校验，正文与元数据分支旧基准返回 `409`，前端保留草稿并弹窗并排对比最新正文）与 N02（修订正文将未归档 `PENDING_REVIEW` 旧报告置 `SUPERSEDED` 且保留 `REVIEWED` 归档，报告台账新增 `reviewable` 标志并对齐 `PENDING_REVIEW` 筛选口径） | B / D | ✅ 已修复并通过 53/53 单测、前端构建与独立库实测回归（双标签页冲突 200/409、合并后保留两处改动、台账与工作台待复核归零对齐、§4.1 SQL 零行）；真实 DeepSeek 联调与 Git 提交待办 |
| 2026-12-27 | 第五轮复验后的修复 | 保留已归档状态，强制更新时提交 JSON 整数版本号与完整原始快照，优化冲突对比，按需注册组件并调整分包 | B/C/D 与公共前端 | 已通过 55 项单测、生产构建、独立 MOCK 库接口及 Chrome 双标签页检查。详见 docs/09 追加记录，真实模型未复测 |
| 2026-12-27 | 文档 16（后台管理中心方案一） | 完成规范同步（`AGENTS.md` / `docs/05` 下载成功二进制例外与 `/api/admin/**` 契约）、双布局壳层（`AdminLayout` + 精简 `MainLayout` + `TopUserMenu`）、管理总控台、数据回收站、医生数据交接、POI Excel 导出、全链路 `sys_user → patient_info → medical_record` 锁序加固与 `ANALYZING` 删除保护；真实 MySQL 8 验收中捕获并修复 `generatePatientNo` / `generateRecordNo` 受 `@TableLogic` 影响导致回收站有当日已删记录时新建撞唯一索引报 500 的缺陷 | A/B/C/D（多智能体并行） | ✅ 已完成：`mvn test` 74/74 通过、`npm run build` 通过、隔离 MySQL 8 测试库 11/11 集成与并发测试组通过（覆盖 FT-15~26/28~31 与 `EXPLAIN`）；导出的 XLSX 已校验 4 工作表 / 空模板 1 行 / 5001 条截断为 5001 行（含表头）。**待办**：重启本地 `8080` 后端加载新代码以进行 `UI-11`/`UI-12`/`FT-27` 真实浏览器端到端检查与 Git 提交 |
| 2026-12-27 | 文档 17（后台管理端实现审阅 F01～F06） | 修复 F01（管理员代录病历沿用患者启用医生为主管人、保留管理员为版本作者并保持 `sys_user→patient_info` 锁序）、F02（`LogErrorSanitizer` 写入侧按异常类别安全摘要 + 日志页/总控台/Excel 三出口统一过滤历史敏感原文）、F03（`createPatient` / `createRecord` 仅对编号唯一键冲突执行 `REQUIRES_NEW` 有界新事务重试）、F04（医生升为管理员前加锁核对在用数据返回 `409 HAS_ACTIVE_DATA` 引导交接，回收站恢复非医生原归属旧档返回 `409 OWNER_ROLE_CHANGED` 支持直接指定接管启用医生无需改回角色）、F05（`doctorCandidates.js` 按 `total` 全分页拉取并按 ID 去重突破 100 条上限）、F06（`AdminDashboardServiceImpl.getDashboard` 加 `@Transactional(readOnly = true, isolation = REPEATABLE_READ)` 统一 MVCC 快照，事务外生成 Excel） | A / B | ✅ 已修复：`mvn test` **83/83** 全部通过（0 失败/0 错误/0 跳过）、前端 `npm run build` 通过、Node 校验 F05（125 账号分页去重）通过、隔离 MySQL 8.4 临时库（3307）实测 F01～F06 全项（含双连接延迟提交并发取号与跨连接提交归档的可重复读快照一致性）通过。**待办**：重启本地 `8080` 后端以进行真实浏览器 `UI-11`/`UI-12`/`FT-27` 验收与 Git 提交 |
| 2026-12-28 | 文档 18（后台管理端修复复审 R01 / R02） | 修复 R01（移除 `LogErrorSanitizer` 中 `startsWith`/`contains` 模糊放行，改为「危险特征拦截 + 固定安全文案完整匹配 + 严格参数模板整串匹配」并约束 `requestId`；业务异常与非 200 `Result` 写入侧新增 `summarizeBusinessResult` 降级为 `业务异常[code=xxx]`，覆盖日志列表/总控台/Excel 三出口）；修复 R02（明确允许管理员新建患者时必填并加锁校验启用医生 `creatorId`，同事务写代建审计摘要；`PatientVO` 增加 `creatorRole`/`creatorStatus`；新增 `GET /api/admin/patients/{id}/ownership-summary` 与 `POST /api/admin/patients/{id}/assign-owner` 为现有非医生名下在用档案及同归属在用病历提供按 `sys_user→patient_info→medical_record` 锁序、可审计的原子归属纠正流程；同步 `PatientManage.vue`、`RecordEdit.vue` 与 `docs/05`） | A / B | ✅ 已修复：`mvn test` **86/86** 通过（0 失败/0 错误/0 跳过）、`mvn -DskipTests package` 与 `npm.cmd run build` 通过；隔离 MySQL 8.4（3307）+ Spring Boot（18080）全链路实测 R02 三条路径（管理员代建患者/管理员代录病历/既有管理员档案纠正与后续 `A→B` 交接）及 R01 三出口（`/api/logs`、`/api/admin/dashboard`、`/api/admin/logs/export` XLSX 回读）全部通过。**待办**：真实浏览器验收（`UI-11`/`UI-12`/`FT-27` 及新建/纠正归属弹窗交互）与 Git 提交 |
| 2026-12-28 | 文档 19（文档 18 修复复验 R03） | 修复 `PatientManage.vue` 归属纠正弹窗异步竞态：新增会话/请求/提交序号（`assignSessionSeq` / `assignRequestSeq` / `assignSubmitSeq` / `doctorCandidatesSeq`），`@close` 与 `@closed` 均立即失效在途请求；仅当前会话最新请求可写回概览、错误与加载态，并核对响应 `patientId`；提交在表单校验前后均复核会话、选中患者 ID 与概览 ID 一致性及无阻塞项，且迟到 `409`/成功不污染或误关新患者弹窗 | B（前端） | ✅ 已修复：Node 直接加载 `PatientManage.vue` 实际函数验证 7 组竞态场景全部通过（迟到成功、迟到失败、同患者关闭重开、刷新竞态、校验中切换患者、`patientId` 不匹配、迟到 `409`），`npm.cmd run build` 通过（后端代码未改动，沿用 86/86 单测通过记录）。**待办**：真实浏览器验收与 Git 提交 |
| 2026-12-28 | 文档 20（患者归属纠正弹窗复验 R04 / R05） | 修复 R04（`refreshAssignSummary` 支持 `{ preserveConflictMsg: true }`，`409` 自动刷新保留「本次提交未生效：…」冲突说明且归属变为医生时追加提示；手动/自动刷新失败均清空 `assignSummary` 标为失效并提示原因，`handleAssignOwnerSubmit` 同步校验 `!assignLoading.value` 阻断旧概览提交；按钮改为 `() => refreshAssignSummary()` 避免传入 `MouseEvent`）；修复 R05（提交成功前先保存 `submitPatientNo`，仅当前会话弹出 `ElMessage.success` 并关窗，旧会话迟到成功改为带患者编号的 `ElMessage.info` 通知并保留列表刷新） | B（前端） | ✅ 已修复：Node 直接加载 `PatientManage.vue` 实际函数验证 R04a/b/c/d、R05 及 R03 回归共 6/6 场景全部通过，`npm.cmd run build` 通过（后端无改动，沿用 86/86 单测记录）。**待办**：真实浏览器端到端验收与 Git 提交 |
| 2026-12-28 | 文档 21（患者归属纠正弹窗回归结论） | 优化 `PatientManage.vue` `409` 自动刷新文案顺序：刷新前仅写入 `本次提交未生效：<原因>`，刷新结束后再按结果分别追加「已自动刷新最新概览，请核对后重新提交」/「已归属医生账号…」/「概览刷新失败，旧概览已失效…」，消除刷新失败时的文案矛盾 | B（前端） | ✅ 已修复：Node 复验 6/6 场景通过（含断言无矛盾文案）且 `npm.cmd run build` 通过（后端无改动，沿用 86/86 单测记录）。**待办**：真实浏览器联调验收与 Git 提交 |
| 2026-12-28 | 文档 22（后台管理端最终浏览器验收） | Chrome 159 实机验收，Vite 生产构建、独立 MySQL 8.4.9 和本地 MOCK 后端 | A / B | UI-11、UI-12、FT-27、归属纠正 R03～R05、代建、导出、恢复及跨科室交接通过。待调整删除提示，说明管理员可恢复。详见 docs/22 与 7 张截图。 |
| 2026-12-30 | 病历分析与质控复核第二轮界面精修 | 保留双栏、Tab、章节阅读器和单项展开。调整中文行宽与层级，修复质控筛选推进和高亮同步，区分评分缺失与加载失败，完善归档引导 | 前端 A / C / D | 已通过前端构建、后端 test-compile 和三个视口的 Chromium 模拟接口回归。 |
| 2026-12-30 | 边框、异常标签与统计来源复查 | 去除提醒色边与常规标签，过滤演示预填评分和耗时，修复无样本默认满分及质控失败降级。保留现有评分规则，失败回滚并提示重试 | 前后端 A / B / C / D | 构建、后端 88 项测试、三个视口交互及 13 页边框检查通过。独立 MySQL 与本地 MOCK 实测新报告 84 分。 |
| 2026-12-30 | 全站宽度、对齐与操作栏复查 | 共用页面宽度，合并筛选与表格、双栏和仪表盘分组，收纳低频行操作。修复旧版引文与高亮错位，不修改原文 | 前端 A / B / C / D | 前端构建、后端 test-compile、13 页三个视口尺寸核对和菜单测试通过。隔离库与 MOCK 测试。 |
| 2026-12-31 | 前端重构回归 | 修复工作台跳转丢失状态与风险筛选、病历与报告错配、版本切换后刷新回退、预览失败残留旧内容、非重复分析冲突误弹确认框和复核状态过期仍可操作等问题。更正回收站恢复提示。 | 前端 A / B / C / D | 生产构建、后端 test-compile 和打包通过，88 项单测全部通过。[浏览器回归脚本](../scripts/check-ui-polish.cjs) 覆盖三个桌面尺寸，跨页与冲突用例在 1366 × 768 运行。独立 MySQL 8.4、Spring Boot 与 Chrome 实测医生新建、分析、问答、复核归档及管理员页面。仅使用模拟数据和 MOCK，未调用真实 DeepSeek。 |
| 2026-12-31 | 重构版演示图册 | 使用 9a07a49 生产构建重拍 36 张，新增管理总控台、医生交接、删除确认和回收站 4 张。更新首页、使用手册与离线图册。 | 前端 A / B / C / D | 独立 MySQL 8.4、Chrome 1600 × 1080、MOCK。实测高亮定位、质控归档、双标签编辑冲突、重复分析和回收站。见[新版图册](../docs/demo-gallery/README.md)。 |
| 2026-12-31 | 全站消息提示 | 将 ElMessage 移至底部居中，距底边 24px，2 秒后淡出，相同提示合并并支持手动关闭。 | 前端 A | 前端构建、后端 test-compile 和现有浏览器回归通过。Chromium 模拟接口在 1366×768、1440×900、1920×1080 下验证提示位置、自动消失、重复合并、手动关闭及提示期间的顶部导航、分页、问答输入和归档按钮交互。 |
