# 成员 B 开发任务单：患者与病历管理

> **分支名**：`feat/b-patient-record`  
> **建议完成时间**：Day 2 ~ Day 5

---

## 1. 开发前必须阅读
- `AGENTS.md`
- `docs/03-系统架构设计说明书.md`
- `docs/04-数据库详细设计说明书.md`（重点：`patient_info`、`medical_record`、`medical_record_version`）
- `docs/05-API接口设计说明书.md`（重点：第 3 节全部接口）
- `docs/06-前端页面与交互设计.md` & `docs/prototype/index.html`（患者管理、病历管理、病历编辑、历史版本与历史病历抽屉）
- `docs/08-编码规范与协作指南.md`

---

## 2. 开发范围与精确文件清单

### 2.1 后端文件清单（仅修改以下专属文件）
- **Controller**：
  - `controller/PatientController.java`：
    - `GET /api/patients`、`GET /api/patients/{id}`、`POST /api/patients`、`PUT /api/patients/{id}`、`DELETE /api/patients/{id}`、`GET /api/patients/{id}/records`
  - `controller/MedicalRecordController.java`：
    - `POST /api/records/parse-file`（上传 `.txt/.pdf/.docx` 解析文本）
    - `GET /api/records`、`POST /api/records`、`GET /api/records/{id}`、`PUT /api/records/{id}`、`DELETE /api/records/{id}`
    - `GET /api/records/{id}/versions`、`GET /api/versions/{versionId}`
- **Service**：
  - `service/PatientService.java` & `service/impl/PatientServiceImpl.java`
  - `service/FileParseService.java` & `service/impl/FileParseServiceImpl.java`（使用 Apache PDFBox + Apache POI + UTF-8 读取）
  - `service/MedicalRecordService.java` & `service/impl/MedicalRecordServiceImpl.java`
- **DTO (`dto/patient/`, `dto/record/`)**：
  - `CreatePatientReq`, `UpdatePatientReq`, `PatientQueryReq`, `PatientVO`
  - `CreateRecordReq`, `UpdateRecordReq`, `RecordQueryReq`, `RecordListItemVO`, `RecordDetailVO`, `RecordVersionVO`, `FileParseVO`
- **单元测试**：
  - `src/test/java/com/medai/service/FileParseServiceTest.java` (UT-03)
  - `src/test/java/com/medai/common/HashUtilTest.java` (UT-04)

### 2.2 前端文件清单
- `frontend/src/api/patient.js`、`frontend/src/api/record.js`
- `frontend/src/views/PatientManage.vue`（分页搜索、新建/编辑弹窗、删除校验、右侧“历史病历抽屉”）
- `frontend/src/views/RecordManage.vue`（多条件筛选、状态/风险标签、按状态动态显示“发起分析/查看分析/去复核/编辑”按钮）
- `frontend/src/views/RecordEdit.vue`（患者选择、文件上传解析回填、原文编辑、修订说明、右侧“历史版本抽屉”预览历史版本原文）

---

## 3. 核心约束（铁律）
1. **严格的数据归属校验**：
   - `DOCTOR` 查询患者列表默认过滤 `creator_id = UserContext.getUserId()`；查询病历列表默认过滤 `doctor_id = UserContext.getUserId()`。
   - 所有单条查/改/删接口必须校验归属，非本人且非 `ADMIN` 一律抛 `BusinessException(403, "无权访问该数据")`。
2. **敏感字段脱敏**：`PatientVO` 中 `phone` 与 `idCard` 统一调用 `DesensitizeUtil` 脱敏。
3. **版本去重与事务一致性**：
   - 新建病历时必须在 `@Transactional` 内同时插入 `medical_record` 和 `v1` 版 `medical_record_version`，并回填 `current_version_id`。
   - 编辑病历时计算 `HashUtil.sha256(rawContent)`：与当前最新版本的 `contentHash` 相同则**不生成新版本**；不同则创建 `version_no + 1` 新版本并将病历状态置为 `DRAFT`。
4. **文件解析容错**：仅允许 `.txt`/`.pdf`/`.docx` 且 ≤ 10MB；若提取文本为空白，抛 `400` 提示扫描版 PDF 引导手动粘贴。
5. **删除保护**：删除患者前检查是否有关联未删除病历，有则抛 `409`。
6. **禁止修改**公共表结构及 A/C/D 专属文件；写操作接口均需标注 `@OperationLog`。

---

## 4. 验收完成标准
- [ ] `mvn test` 通过（UT-03、UT-04 全绿），`npm run build` 无报错。
- [ ] 通过 `docs/09-测试方案与测试用例.md` 中的 **FT-03、FT-04、FT-05、FT-06**。
- [ ] 登录 `dr_li` 无法查看或修改 `dr_zhang` 的任何患者与病历（接口返回 `403`）。
- [ ] 上传中文 `.docx`/`.pdf` 病历可准确提取文本并保存为 `v1`，修改保存后生成 `v2` 且可在抽屉回看 `v1` 原文。
- [ ] 更新 `tasks/STATUS.md`。
