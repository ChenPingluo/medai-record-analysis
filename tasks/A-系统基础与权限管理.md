# 成员 A 开发任务单：系统基础与权限管理

> **分支名**：`feat/a-auth-system`  
> **建议完成时间**：Day 2 ~ Day 4（并在 Day 7~10 统筹集成与部署）

---

## 1. 开发前必须阅读
- `AGENTS.md`
- `docs/03-系统架构设计说明书.md`
- `docs/04-数据库详细设计说明书.md`（重点：`sys_user`、`sys_operation_log`）
- `docs/05-API接口设计说明书.md`（重点：第 1、2 节）
- `docs/06-前端页面与交互设计.md` & `docs/prototype/index.html`（登录、用户管理、日志管理）
- `docs/08-编码规范与协作指南.md`

---

## 2. 开发范围与精确文件清单

### 2.1 后端文件清单（仅修改以下专属文件）
- **Controller**：
  - `controller/AuthController.java`：`POST /api/auth/login`、`GET /api/auth/me`、`PUT /api/auth/profile`、`PUT /api/auth/password`
  - `controller/UserController.java`（类级 `@RequireAdmin`）：`GET /api/users`、`POST /api/users`、`PUT /api/users/{id}`、`PATCH /api/users/{id}/status`、`POST /api/users/{id}/reset-password`
  - `controller/OperationLogController.java`（类级 `@RequireAdmin`）：`GET /api/logs`
- **Service & Aspect**：
  - `service/AuthService.java` & `service/impl/AuthServiceImpl.java`
  - `service/UserService.java` & `service/impl/UserServiceImpl.java`
  - `service/OperationLogService.java` & `service/impl/OperationLogServiceImpl.java`
  - `common/aspect/OperationLogAspect.java`（完善环绕通知，记录模块、动作、URI、IP、耗时、状态及异常摘要）
- **DTO (`dto/auth/`, `dto/user/`, `dto/log/`)**：
  - `LoginReq`, `LoginVO`, `UserInfoVO`, `UpdateProfileReq`, `UpdatePasswordReq`
  - `CreateUserReq`, `UpdateUserReq`, `UpdateUserStatusReq`, `UserQueryReq`
  - `OperationLogQueryReq`, `OperationLogVO`
- **单元测试**：
  - `src/test/java/com/medai/common/DesensitizeUtilTest.java` (UT-01)
  - `src/test/java/com/medai/common/JwtUtilTest.java` (UT-02)

### 2.2 前端文件清单
- `frontend/src/api/auth.js`、`api/user.js`、`api/log.js`
- `frontend/src/views/Login.vue`（参考原型：左医疗蓝介绍+右登录表单+快捷演示账号填充）
- `frontend/src/views/UserManage.vue`（搜索筛选、新增/编辑医生弹窗、启停开关、重置密码确认）
- `frontend/src/views/LogManage.vue`（按操作人/模块/状态/时间筛选、异常详情弹窗、展示 `requestId`）
- 完善 `layout/MainLayout.vue` 顶部个人资料/改密码弹窗与按 `isAdmin` 动态展示菜单。

---

## 3. 核心约束（铁律）
1. **严禁**在任何响应 VO 中返回 `passwordHash`。
2. 禁止管理员禁用自己（`id.equals(UserContext.getUserId())` 时抛 `400`）。
3. 用户名重复新增时抛 `409`；禁用账号登录时抛 `403`。
4. AOP 日志保存必须在 `try-catch` 内进行，防止日志表异常导致业务接口崩溃，同时切面捕获的业务异常必须**原样重抛**。
5. **禁止修改** B/C/D 专属模块文件及 `sql/schema.sql`。

---

## 4. 验收完成标准
- [ ] `mvn test` 通过（UT-01、UT-02 全绿），`npm run build` 无报错。
- [ ] 通过 `docs/09-测试方案与测试用例.md` 中的 **FT-01、FT-02、FT-14**。
- [ ] 医生登录不可见管理菜单且直调 `/api/users` 返回 `403`。
- [ ] 登录、新增用户、修改密码、异常报错均能在日志管理页查询到对应 AOP 记录。
- [ ] 更新 `tasks/STATUS.md`。
