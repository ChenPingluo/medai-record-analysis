# 前端重构界面审查图集（UI Review）

> 本分支仅用于临时展示前端重构后的页面截图，方便逐页指出界面/交互问题；**未改动 `main` 分支代码**，验收完成后可直接删除本分支。  
> 截图采集自当前最新前端代码（默认内联展示 `1440×900`，每张图下方提供 `1366×768` 与 `1920×1080` 原图链接）。  
> **反馈方式**：直接报编号即可（例如 `P03 表格...`、`P06 右栏...`、`S04 ...`）。

---

## 目录索引

### 一、全站 13 个主页面（`P01` – `P13`）

| 编号 | 页面 | 角色端 | 跳转 |
| :--- | :--- | :--- | :--- |
| **P01** | 登录页 | 公共 | [查看](#p01-登录页) |
| **P02** | 医生工作台 | 临床端 | [查看](#p02-医生工作台) |
| **P03** | 患者管理 | 临床端 | [查看](#p03-患者管理) |
| **P04** | 病历管理 | 临床端 | [查看](#p04-病历管理) |
| **P05** | 新建 / 编辑病历 | 临床端 | [查看](#p05-新建--编辑病历) |
| **P06** | 病历智能分析页 | 临床端 | [查看](#p06-病历智能分析页) |
| **P07** | 病历质控复核页 | 临床端 | [查看](#p07-病历质控复核页) |
| **P08** | 历史报告 | 临床端 | [查看](#p08-历史报告) |
| **P09** | 后台总控台 | 管理端 | [查看](#p09-后台总控台) |
| **P10** | 用户管理 | 管理端 | [查看](#p10-用户管理) |
| **P11** | Prompt 模板管理 | 管理端 | [查看](#p11-prompt-模板管理) |
| **P12** | 操作日志审计 | 管理端 | [查看](#p12-操作日志审计) |
| **P13** | 回收站 | 管理端 | [查看](#p13-回收站) |

### 二、行操作折叠菜单（`M01` – `M03`）
- [M01 患者管理行菜单](#m01-患者管理行菜单) · [M02 病历管理行菜单](#m02-病历管理行菜单) · [M03 历史报告行菜单](#m03-历史报告行菜单)

### 三、分析页与复核页关键交互状态（`S01` – `S11`）
- [S01 分析概览（长病历）](#s01-分析概览长病历) · [S02 关键指标 Tab](#s02-关键指标-tab) · [S03 诊断参考 Tab](#s03-诊断参考-tab) · [S04 草稿 / 未分析空态](#s04-草稿--未分析空态) · [S05 分析报告加载失败](#s05-分析报告加载失败)
- [S06 质控复核默认展开严重项](#s06-质控复核默认展开严重项) · [S07 原文未定位提示](#s07-原文未定位提示) · [S08 严重项清空后状态](#s08-严重项清空后状态) · [S09 复核完成 / 已归档只读](#s09-复核完成--已归档只读) · [S10 质控项为空态](#s10-质控项为空态) · [S11 质控数据缺失态](#s11-质控数据缺失态)

---

## 一、全站 13 个主页面

### P01 登录页
其他尺寸：[1366×768](images/pages/1366-login.png) · [1920×1080](images/pages/1920-login.png)

![P01 登录页](images/pages/1440-login.png)

### P02 医生工作台
其他尺寸：[1366×768](images/pages/1366-workbench.png) · [1920×1080](images/pages/1920-workbench.png)

![P02 医生工作台](images/pages/1440-workbench.png)

### P03 患者管理
其他尺寸：[1366×768](images/pages/1366-patients.png) · [1920×1080](images/pages/1920-patients.png)

![P03 患者管理](images/pages/1440-patients.png)

### P04 病历管理
其他尺寸：[1366×768](images/pages/1366-records.png) · [1920×1080](images/pages/1920-records.png)

![P04 病历管理](images/pages/1440-records.png)

### P05 新建 / 编辑病历
其他尺寸：[1366×768](images/pages/1366-edit.png) · [1920×1080](images/pages/1920-edit.png)

![P05 新建 / 编辑病历](images/pages/1440-edit.png)

### P06 病历智能分析页
其他尺寸：[1366×768](images/pages/1366-analysis.png) · [1920×1080](images/pages/1920-analysis.png)

![P06 病历智能分析页](images/pages/1440-analysis.png)

### P07 病历质控复核页
其他尺寸：[1366×768](images/pages/1366-review.png) · [1920×1080](images/pages/1920-review.png)

![P07 病历质控复核页](images/pages/1440-review.png)

### P08 历史报告
其他尺寸：[1366×768](images/pages/1366-reports.png) · [1920×1080](images/pages/1920-reports.png)

![P08 历史报告](images/pages/1440-reports.png)

### P09 后台总控台
其他尺寸：[1366×768](images/pages/1366-dashboard.png) · [1920×1080](images/pages/1920-dashboard.png)

![P09 后台总控台](images/pages/1440-dashboard.png)

### P10 用户管理
其他尺寸：[1366×768](images/pages/1366-users.png) · [1920×1080](images/pages/1920-users.png)

![P10 用户管理](images/pages/1440-users.png)

### P11 Prompt 模板管理
其他尺寸：[1366×768](images/pages/1366-prompts.png) · [1920×1080](images/pages/1920-prompts.png)

![P11 Prompt 模板管理](images/pages/1440-prompts.png)

### P12 操作日志审计
其他尺寸：[1366×768](images/pages/1366-logs.png) · [1920×1080](images/pages/1920-logs.png)

![P12 操作日志审计](images/pages/1440-logs.png)

### P13 回收站
其他尺寸：[1366×768](images/pages/1366-recycle.png) · [1920×1080](images/pages/1920-recycle.png)

![P13 回收站](images/pages/1440-recycle.png)

---

## 二、行操作折叠菜单

### M01 患者管理行菜单
![M01 患者管理行菜单](images/pages/1440-patients-menu.png)

### M02 病历管理行菜单
![M02 病历管理行菜单](images/pages/1440-records-menu.png)

### M03 历史报告行菜单
![M03 历史报告行菜单](images/pages/1440-reports-menu.png)

---

## 三、分析页与复核页关键交互状态

### S01 分析概览（长病历）
其他尺寸：[1366×768](images/states/1366-analysis.png) · [1920×1080](images/states/1920-analysis.png)

![S01 分析概览](images/states/1440-analysis.png)

### S02 关键指标 Tab
其他尺寸：[1366×768](images/states/1366-indicators.png) · [1920×1080](images/states/1920-indicators.png)

![S02 关键指标 Tab](images/states/1440-indicators.png)

### S03 诊断参考 Tab
其他尺寸：[1366×768](images/states/1366-diagnoses.png) · [1920×1080](images/states/1920-diagnoses.png)

![S03 诊断参考 Tab](images/states/1440-diagnoses.png)

### S04 草稿 / 未分析空态
其他尺寸：[1366×768](images/states/1366-draft.png) · [1920×1080](images/states/1920-draft.png)

![S04 草稿 / 未分析空态](images/states/1440-draft.png)

### S05 分析报告加载失败
其他尺寸：[1366×768](images/states/1366-error.png) · [1920×1080](images/states/1920-error.png)

![S05 分析报告加载失败](images/states/1440-error.png)

### S06 质控复核默认展开严重项
其他尺寸：[1366×768](images/states/1366-review.png) · [1920×1080](images/states/1920-review.png)

![S06 质控复核默认展开严重项](images/states/1440-review.png)

### S07 原文未定位提示
其他尺寸：[1366×768](images/states/1366-unlocated.png) · [1920×1080](images/states/1920-unlocated.png)

![S07 原文未定位提示](images/states/1440-unlocated.png)

### S08 严重项清空后状态
其他尺寸：[1366×768](images/states/1366-high-cleared.png) · [1920×1080](images/states/1920-high-cleared.png)

![S08 严重项清空后状态](images/states/1440-high-cleared.png)

### S09 复核完成 / 已归档只读
其他尺寸：[1366×768](images/states/1366-done.png) · [1920×1080](images/states/1920-done.png)

![S09 复核完成 / 已归档只读](images/states/1440-done.png)

### S10 质控项为空态
其他尺寸：[1366×768](images/states/1366-empty.png) · [1920×1080](images/states/1920-empty.png)

![S10 质控项为空态](images/states/1440-empty.png)

### S11 质控数据缺失态
其他尺寸：[1366×768](images/states/1366-missing.png) · [1920×1080](images/states/1920-missing.png)

![S11 质控数据缺失态](images/states/1440-missing.png)
