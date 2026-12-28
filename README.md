# 基于 Spring Boot + DeepSeek 的智能病历分析系统

> 教学演示项目，仅使用虚构病历。预设账号和密码公开，仅限本机演示。请勿连接真实患者数据或直接部署到公网。

**[浏览 36 张实机截图](docs/demo-gallery/README.md) · [下载完整图册 ZIP](https://github.com/ChenPingluo/medai-record-analysis/raw/main/docs/MedAI-gallery.zip)**

解压后打开 `demo-gallery/index.html` 即可离线浏览、按模块筛选和用方向键翻页。截图使用教学模拟数据和 Mock 模式。

![医生工作台](docs/demo-gallery/02-医生工作台.png)

| 原文证据高亮 | 质控拦截 | 编辑冲突对比 |
| --- | --- | --- |
| ![原文证据高亮](docs/demo-gallery/09-原文证据高亮.png) | ![质控拦截](docs/demo-gallery/15-严重质控拦截.png) | ![编辑冲突](docs/demo-gallery/23-正文冲突对比.png) |

> 扬州大学信息与人工智能学院 2027 届毕业生工程项目实践（选题 28）  
> **团队规模**：4 人并行协作（成员 A / B / C / D）｜**研发周期**：10 天敏捷交付

---

## 1. 项目简介

管理员登录后进入管理总控台，可切换到临床工作区。后台支持用户与模板管理、质控统计、数据交接、回收站恢复和 Excel 导出。

[后台管理端浏览器验收与截图](docs/22-后台管理端最终浏览器验收.md) · [管理总控台预览](docs/acceptance-22/dashboard.png)

本系统面向临床医生与病案质控场景，采用 **Spring Boot 3 + Vue 3 + MySQL 8 + DeepSeek API** 架构，实现从**病历版本化录入**、**DeepSeek 结构化抽取与原文溯源高亮**、**规则 + AI 双重病历质控**到**医生人工修正复核归档**的完整闭环，并提供单病历多轮 AI 问答与可视化数据看板。

### 核心特色（精简、实用、答辩高光）
1. **病历多版本追踪**：修改病历自动生成新版本（`v1/v2/...`）并计算 SHA-256 摘要，支持版本历史查看与避免无意义重复分析。
2. **结构化分析 + 原文证据溯源**：DeepSeek 提取主诉、症状、异常指标、风险等级、疑似诊断与诊疗建议，后端执行精准/模糊原文定位算法，前端点击任意结论可自动滚动并高亮对应病历原文。
3. **规则 + AI 双重病历质控与人工复核**：内嵌确定性病历质控规则引擎（缺项检查、过敏史冲突预警等）+ AI 语义质控，医生可逐条处置质控问题、修正结构化字段并确认归档。
4. **单病历上下文多轮问答**：针对当前病历向 DeepSeek 追问禁忌症、随访方案或患者宣教文案。
5. **离线 Mock 兜底机制**：支持一键切换 `REAL / MOCK` 模式，支持离线演示。

---

## 2. 仓库文档与目录导航

```text
my-internship/
├── AGENTS.md                        # ⭐ AI 编程最高规范（开发前必读）
├── README.md                        # 本文件
├── docs/                            # 完整设计文档（同步作为实习提交材料）
│   ├── 01-需求分析说明书.md
│   ├── 02-项目计划与实施方案.md
│   ├── 03-系统架构设计说明书.md
│   ├── 04-数据库详细设计说明书.md
│   ├── 05-API接口设计说明书.md
│   ├── 06-前端页面与交互设计.md
│   ├── 07-DeepSeek智能分析设计.md
│   ├── 08-编码规范与协作指南.md
│   ├── 09-测试方案与测试用例.md
│   ├── 10-部署与运行指南.md
│   ├── test-screenshots/            # ✅ 2026-12-27 实测截图与自动化结果 JSON
│   └── prototype/index.html         # ⭐ 可直接在浏览器打开的交互式前端原型
├── tasks/                           # 4人并行 AI 开发任务单与进度跟踪
│   ├── 00-公共工程初始化.md
│   ├── A-系统基础与权限管理.md
│   ├── B-患者与病历管理.md
│   ├── C-DeepSeek智能分析.md
│   ├── D-病历质控与人工复核.md
│   ├── 05-系统联调与验收.md
│   ├── AI编程指令模板.md            # ⭐ 可直接复制给 DeepSeek 的开发/返工提示词
│   └── STATUS.md                    # 团队实时进度看板
├── scripts/                         # ✅ Windows 一键启停/重置脚本（双击 .bat 或 PowerShell 执行）
│   ├── start-all.ps1 / .bat         # 一键启动 MySQL+后端+前端并自动等待初始化完成
│   ├── stop-all.ps1 / .bat          # 停止前后端进程
│   └── reset-dev-db.ps1 / .bat      # 重置演示库为干净种子数据并重启后端
├── prompts/
│   └── medical-analysis-v1.txt      # DeepSeek 病历分析 System Prompt
├── sql/
│   ├── schema.sql                   # MySQL 8.0 完整建表脚本（9张表）
│   └── init_data.sql                # 初始化测试账号、患者、病历与示例报告
├── backend/                         # Spring Boot 3 后端工程（已实现全部模块并通过 40 项单测）
└── frontend/                        # Vue 3 + Element Plus 前端工程（13 个页面，临床工作区与后台管理中心双布局）
```

---

## 3. 快速上手（给团队成员）

### 第一步：预览前端交互原型
直接用浏览器打开 `docs/prototype/index.html`，无需启动任何服务即可体验 10 个核心页面的布局、交互与原文高亮效果。

### 第二步：准备数据库与环境
1. 安装 JDK 17、Maven 3.9+、Node.js 18+、MySQL 8.0。
2. 在 MySQL 中依次执行 `sql/schema.sql` 与 `sql/init_data.sql`（自动创建 `med_ai_db` 及预置数据）。
3. 配置环境变量：
   - 请在后端终端设置 DB_USERNAME、DB_PASSWORD 和 JWT_SECRET。签名密钥使用至少 32 字节独立随机值，勿提交到仓库。配置示例见 [部署指南](docs/10-部署与运行指南.md)。
   - `DEEPSEEK_API_KEY`（DeepSeek API Key；若暂未申请，设置 `DEEPSEEK_MOCK_ENABLED=true` 即可全功能离线运行）

### 第三步：按第 4.3 节启动已实现的系统

以下为原团队开发流程，运行项目可跳过。
1. 组长（成员 A）先按 `tasks/00-公共工程初始化.md` 搭建好公共骨架并推送到 `main` 分支。
2. 成员 A / B / C / D 各自检出特性分支，打开自己对应的 `tasks/*.md` 与 `tasks/AI编程指令模板.md`，借助 DeepSeek 严格按文档开发。
3. 每日下班前合入集成测试并更新 `tasks/STATUS.md`。

### 预置演示账号（密码均为 `123456`）
| 账号 | 角色 | 姓名 | 科室 |
| :--- | :--- | :--- | :--- |
| `admin` | 管理员 (`ADMIN`) | 系统管理员 | 信息科 |
| `dr_zhang` | 医生 (`DOCTOR`) | 张明远 | 心血管内科 |
| `dr_li` | 医生 (`DOCTOR`) | 李静雅 | 呼吸内科 |

---

## 4. 一键启动与本地实测指南（2026-12-27 更新）

项目全部模块已开发完成并集成验收通过。Windows 下可直接使用 `scripts/` 目录脚本一键启动与重置（所有 `.ps1` 均为带 BOM 的 UTF-8，兼容系统自带 PowerShell 5.1，可双击 `.bat` 或在 PowerShell 中执行）：

### 4.1 一键启动 / 停止 / 重置演示数据
```powershell
# 一键启动：确保 MySQL 运行 → 启动后端(8080)并等待初始密码 BCrypt 转换完成 → 启动前端(5173) → 自动打开浏览器
scripts\start-all.bat
# （也可运行 powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1）

# 停止前后端（默认保留 3307 开发 MySQL 服务，加 -IncludeMySQL 可连库一起停）
scripts\stop-all.bat

# 重置数据库为干净的初始种子数据（清空测试期新增病历/报告，重新导入 sql/schema.sql + init_data.sql 并重启后端）
scripts\reset-dev-db.bat
```

> Windows 辅助脚本默认查找 3307 端口的独立 MySQL 服务，使用前检查脚本配置。推荐先按 4.3 节手动启动。
> 手动启动默认连接本机 MySQL 的 3306 端口。初始化脚本会重建同名表，请使用空的演示数据库。

### 4.2 MOCK 与 REAL（真实 DeepSeek API）模式切换
- **MOCK 离线模式（默认，`DEEPSEEK_MOCK_ENABLED=true`）**：无需 API Key、断网可用，返回与当前病历原文真实子串匹配的动态结构化抽取与用药冲突质控建议，适合离线开发与答辩兜底演示。
- **REAL 真实调用模式**：设置系统环境变量 `DEEPSEEK_API_KEY=<你的Key>`、`DEEPSEEK_MOCK_ENABLED=false` 后重启后端（或执行 `scripts\start-backend.ps1 -Mode REAL -Build`）即可切换为真实 DeepSeek 接口调用。Key 仅从后端环境变量读取，前端与代码中绝不出现。也可在 `backend/src/main/resources/application.yml` 支持的 `DEEPSEEK_BASE_URL`、`DEEPSEEK_MODEL` 环境变量中覆盖端点与模型。

### 4.3 手动命令启动（通用跨平台方式）
```bash
# 后端（需 JDK 17 + Maven 3.9+，在 backend 目录）
mvn clean package          # 自动执行全部 86 个单元测试
java -jar target/med-ai-backend-1.0.0.jar

# 前端（需 Node 18+，在 frontend 目录）
npm ci
npm run dev                # 访问 http://localhost:5173（/api 自动代理到 8080）
```

### 4.4 验收结果与演示推荐剧本
- **自动化实测结果（2026-12-27）**：
  - 当前后端单测 86 项通过，前端生产构建通过。以下接口与浏览器结果为开发阶段记录，真实 DeepSeek 成功调用仍需单独验收。
  - 接口测试：FT-01 ~ FT-14 及附加 Prompt/导出用例 **15/15** 全部通过（含 REAL 模式错误 Key `502` 与 `FAILED` 回滚验证）。
  - 浏览器 UI 测试：11 个页面 10 个场景 **10/10** 通过（JS 异常 0、控制台 error 0），并完成溯源聚焦、AI 问答、409 高危拦截、质控处置归档联动工作台、UI 上传 DOCX 自动解析建病历分析等深度交互实测。
  - 详情见 `docs/09-测试方案与测试用例.md`、`tasks/STATUS.md` 及 `docs/test-screenshots/` 内 18 张实测截图与结果 JSON。
- **现场演示推荐五步剧本**：
  1. 用 `dr_zhang / 123456` 登录 → 工作台查看 KPI 与 3 张 ECharts 图表；
  2. 进入【患者管理】查看手机号/身份证自动脱敏与「历史病历」抽屉；进入【病历管理】→ 编辑 `1001` 查看 `v1/v2` 历史版本；
  3. 进入病历 `1001`【智能分析】页 → 点击右侧「📍 溯源」观察左侧原文橙框平滑滚动高亮 → 打开「AI 病历助手」问「能用阿司匹林吗？」查看结合过敏史的禁忌提醒；
  4. 点击【前往质控复核】→ 未处置 HIGH 直接点【确认复核归档】触发真实 **409 拦截弹窗** → 点击【去处置严重缺陷】逐条确认/修订 2 条 HIGH → 填写复核意见归档成功 → 回【工作台】看待复核减 1、已归档加 1；
  5. 退出换 `admin / 123456` 查看【Prompt 模板】【用户管理】【日志管理】（含刚才的 409 失败与 403 越权审计记录）；换 `dr_li` 登录验证越权隔离（访问他人数据提示 `403`）。
