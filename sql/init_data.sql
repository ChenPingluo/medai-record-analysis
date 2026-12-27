-- ============================================================================
-- 基于 Spring Boot + DeepSeek 的智能病历分析系统 —— 初始化测试数据脚本
-- 说明：
--   1. 请先执行 sql/schema.sql，再执行本脚本。
--   2. 演示账号初始密码均为 123456。后端启动时的 PasswordBootstrapRunner
--      会自动将带有 'PLAIN:' 前缀的初始化密码转换为标准 BCrypt 密文写回数据库，
--      保证在任意环境均能 100% 稳定登录。
-- ============================================================================

USE `med_ai_db`;
SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. 初始化用户（1 管理员 + 2 医生，用于权限与数据归属隔离测试）
-- ----------------------------------------------------------------------------
INSERT INTO `sys_user` (`id`, `username`, `password_hash`, `real_name`, `department`, `title`, `phone`, `role`, `status`) VALUES
(1, 'admin',    'PLAIN:123456', '系统管理员', '信息科',     '系统管理员', '13800000001', 'ADMIN',  1),
(2, 'dr_zhang', 'PLAIN:123456', '张明远',     '心血管内科', '副主任医师', '13812345678', 'DOCTOR', 1),
(3, 'dr_li',    'PLAIN:123456', '李静雅',     '呼吸内科',   '主治医师',   '13987654321', 'DOCTOR', 1);

-- ----------------------------------------------------------------------------
-- 2. 初始化默认 DeepSeek Prompt 模板
-- ----------------------------------------------------------------------------
INSERT INTO `prompt_template` (`id`, `template_code`, `name`, `system_prompt`, `model_name`, `temperature`, `is_default`, `status`, `updated_by`) VALUES
(1, 'MEDICAL_ANALYSIS_V1', '通用临床病历智能分析模板 v1',
'你是一名严谨的临床病历分析与质控助手。请仔细阅读提供的患者信息与病历原文，严格按照指定 JSON Schema 输出结构化分析结果与质控提示。要求：\n1. 仅输出合法 JSON 对象，严禁输出任何 Markdown 标记或额外解释文字。\n2. 所有 evidenceQuote 必须逐字摘自病历原文（长度 6~40 字），严禁改写或杜撰；若原文未提及请留空字符串。\n3. 严格依据客观病历内容给出 1~3 个疑似诊断方向、风险等级（LOW/MEDIUM/HIGH）、检查与用药注意事项及病历书写质控提醒。\n4. 禁止给出确定性处方，需体现临床辅助参考定位。',
'deepseek-chat', 0.20, 1, 1, 1);

-- ----------------------------------------------------------------------------
-- 3. 初始化患者档案（dr_zhang 名下 2 位，dr_li 名下 1 位）
-- ----------------------------------------------------------------------------
INSERT INTO `patient_info` (`id`, `patient_no`, `name`, `gender`, `age`, `phone`, `id_card`, `allergy_history`, `past_history`, `creator_id`, `deleted`) VALUES
(101, 'PT202612270001', '王建国', 'MALE',   62, '13852718899', '321002196405121234', '青霉素过敏、阿司匹林不耐受（曾致胃出血）', '高血压病史10年，2型糖尿病史6年，吸烟史30年', 2, 0),
(102, 'PT202612270002', '陈淑芳', 'FEMALE', 48, '13952726655', '321003197809234567', '无明确过敏史',                               '甲状腺结节随访2年',                           2, 0),
(103, 'PT202612270003', '赵志强', 'MALE',   35, '13752739900', '321081199103157890', '头孢类抗生素皮疹史',                         '支气管哮喘病史5年',                           3, 0);

-- ----------------------------------------------------------------------------
-- 4. 初始化病历主表（覆盖 PENDING_REVIEW / REVIEWED / DRAFT 三种状态）
-- ----------------------------------------------------------------------------
INSERT INTO `medical_record` (`id`, `record_no`, `patient_id`, `doctor_id`, `department`, `visit_type`, `visit_date`, `title`, `current_version_id`, `current_version_no`, `latest_report_id`, `latest_risk_level`, `status`, `deleted`) VALUES
(1001, 'MR202612270001', 101, 2, '心血管内科', 'EMERGENCY',  '2026-12-25', '反复胸闷伴胸骨后压榨样疼痛3天', 2002, 2, 3001, 'HIGH',   'PENDING_REVIEW', 0),
(1002, 'MR202612270002', 102, 2, '心血管内科', 'OUTPATIENT', '2026-12-26', '阵发性心悸伴头晕1周门诊病历',   2003, 1, 3002, 'MEDIUM', 'REVIEWED',       0),
(1003, 'MR202612270003', 103, 3, '呼吸内科',   'OUTPATIENT', '2026-12-27', '受凉后咳嗽咳黄痰伴喘息4天',     2004, 1, NULL, NULL,     'DRAFT',          0);

-- ----------------------------------------------------------------------------
-- 5. 初始化病历版本表（病历 1001 包含 v1、v2 两个版本用于演示版本追溯）
-- ----------------------------------------------------------------------------
INSERT INTO `medical_record_version` (`id`, `record_id`, `version_no`, `raw_content`, `content_hash`, `source_type`, `file_name`, `change_note`, `created_by`) VALUES
(2001, 1001, 1,
'主诉：反复胸闷3天。\n现病史：患者3天前活动后出现胸闷，休息后略缓解，今晨加重伴出冷汗，急诊来院。\n既往史：高血压10年，糖尿病6年。\n体格检查：BP 168/98mmHg，HR 102次/分，双肺呼吸音粗。\n初步处理：拟予阿司匹林口服抗血小板并完善心电图检查。',
'a1b2c3d4e5f60001a1b2c3d4e5f60001a1b2c3d4e5f60001a1b2c3d4e5f60001',
'MANUAL', NULL, '初始急诊录入', 2),

(2002, 1001, 2,
'主诉：反复胸闷伴胸骨后压榨样疼痛3天，加重3小时。\n现病史：患者3天前快走后出现胸骨后闷痛，向左侧肩背部放射，每次持续5-10分钟，休息可稍缓解。今晨5时无明显诱因胸痛剧烈，伴大汗淋漓、恶心，急诊入科。\n既往史：高血压病史10年，平时不规律服药；2型糖尿病6年；吸烟30年，每日20支。\n过敏史：青霉素过敏，既往服用阿司匹林后曾发生消化道出血。\n体格检查：T 36.6℃，P 104次/分，R 22次/分，BP 168/98mmHg，SpO2 94%。神清，痛苦貌，双肺底可闻及少量湿啰音，心率104次/分，律齐，未闻及明显病理性杂音。\n辅助检查：急诊心电图示V1-V4导联ST段弓背向上抬高0.2-0.4mV；高敏肌钙蛋白I(hs-cTnI) 1.85 ng/mL（明显升高）；空腹血糖 11.2 mmol/L。\n初步计划：绝对卧床、吸氧、心电监护，拟予阿司匹林抗血小板并尽快评估急诊冠脉介入治疗。',
'b2c3d4e5f60002b2c3d4e5f60002b2c3d4e5f60002b2c3d4e5f60002b2c3d4e5',
'MANUAL', NULL, '补充心电图、高敏肌钙蛋白检验及过敏史记录', 2),

(2003, 1002, 1,
'主诉：阵发性心悸伴轻度头晕1周。\n现病史：患者1周前劳累及熬夜后出现阵发性心慌、心跳加快，持续数分钟自行缓解，无胸痛、黑矇及晕厥，睡眠质量差。\n既往史：甲状腺结节随访2年，否认高血压、冠心病及糖尿病史。\n过敏史：无明确药物及食物过敏史。\n体格检查：T 36.4℃，P 96次/分，R 18次/分，BP 122/78mmHg，双肺呼吸音清，心律偶有不齐。\n辅助检查：门诊常规心电图示窦性心动过速伴偶发房性早搏；血常规未见明显异常，尚未查甲状腺功能。',
'c3d4e5f60003c3d4e5f60003c3d4e5f60003c3d4e5f60003c3d4e5f60003c3d4',
'FILE_UPLOAD', '陈淑芳_门诊病历.docx', '上传Word病历解析录入', 2),

(2004, 1003, 1,
'主诉：受凉后咳嗽、咳黄脓痰伴喘息4天。\n现病史：患者4天前受凉后出现咳嗽、咳黄色黏痰，夜间伴有明显胸闷气喘，自服止咳糖浆效果不佳，伴低热（最高37.9℃）。\n既往史：支气管哮喘病史5年，平时不规律吸入沙美特罗替卡松。\n体格检查：T 37.8℃，R 22次/分，双肺可闻及散在哮鸣音及少量湿啰音。\n辅助检查：血常规示WBC 12.6×10^9/L，中性粒细胞比例81.4%，CRP 42 mg/L。',
'd4e5f60004d4e5f60004d4e5f60004d4e5f60004d4e5f60004d4e5f60004d4e5',
'MANUAL', NULL, '初始门诊录入', 3);

-- 基于实际入库原文动态计算 SHA-256，确保种子摘要与 raw_content 严格一致
UPDATE `medical_record_version`
SET `content_hash` = SHA2(`raw_content`, 256)
WHERE `id` IN (2001, 2002, 2003, 2004);

-- ----------------------------------------------------------------------------
-- 6. 初始化分析报告（报告 3001 待复核高危，报告 3002 已复核归档）
-- ----------------------------------------------------------------------------
INSERT INTO `analysis_report` (
    `id`, `record_id`, `version_id`, `template_id`, `source`, `model_name`, `status`,
    `risk_level`, `risk_reason`, `summary`,
    `structured_json`, `diagnosis_json`, `suggestions_json`,
    `qc_summary_score`, `duration_ms`, `reviewed_by`, `reviewed_at`, `doctor_comment`, `created_by`
) VALUES
(3001, 1001, 2002, 1, 'MOCK', 'deepseek-chat', 'PENDING_REVIEW',
'HIGH', '存在典型缺血性胸痛、V1-V4导联ST段抬高及高敏肌钙蛋白显著升高，高度提示急性前壁心肌梗死；且初步计划拟用阿司匹林与既往胃出血/不耐受史存在严重用药冲突。',
'62岁男性，合并高血压、糖尿病及长期吸烟史，因反复胸闷胸痛3天、加重3小时伴大汗急诊就诊。心电图示V1-V4导联ST段弓背向上抬高，hs-cTnI 1.85 ng/mL，高度怀疑急性ST段抬高型心肌梗死（STEMI），属极高危临床情形，需立即启动胸痛中心绿色通道并规避阿司匹林出血风险。',
JSON_OBJECT(
    'chiefComplaint', JSON_OBJECT('value', '反复胸闷伴胸骨后压榨样疼痛3天，加重3小时', 'evidenceQuote', '反复胸闷伴胸骨后压榨样疼痛3天，加重3小时', 'startOffset', 3, 'endOffset', 24, 'matchStatus', 'EXACT'),
    'symptoms', JSON_ARRAY(
        JSON_OBJECT('value', '胸骨后闷痛向左肩背部放射', 'evidenceQuote', '胸骨后闷痛，向左侧肩背部放射', 'startOffset', 40, 'endOffset', 54, 'matchStatus', 'EXACT'),
        JSON_OBJECT('value', '胸痛剧烈伴大汗淋漓、恶心', 'evidenceQuote', '胸痛剧烈，伴大汗淋漓、恶心', 'startOffset', 81, 'endOffset', 94, 'matchStatus', 'EXACT')
    ),
    'pastHistory', JSON_ARRAY(
        JSON_OBJECT('value', '高血压10年（不规律服药）、2型糖尿病6年、吸烟30年', 'evidenceQuote', '高血压病史10年，平时不规律服药；2型糖尿病6年；吸烟30年', 'startOffset', 104, 'endOffset', 133, 'matchStatus', 'EXACT')
    ),
    'allergyHistory', JSON_OBJECT('value', '青霉素过敏；阿司匹林致消化道出血史', 'evidenceQuote', '青霉素过敏，既往服用阿司匹林后曾发生消化道出血', 'startOffset', 144, 'endOffset', 166, 'matchStatus', 'EXACT'),
    'abnormalIndicators', JSON_ARRAY(
        JSON_OBJECT('name', '血压', 'value', '168/98 mmHg', 'interpretation', '明显升高', 'evidenceQuote', 'BP 168/98mmHg', 'startOffset', 197, 'endOffset', 210, 'matchStatus', 'EXACT'),
        JSON_OBJECT('name', '急诊心电图', 'value', 'V1-V4导联ST段弓背向上抬高0.2-0.4mV', 'interpretation', '典型急性前壁心肌损伤表现', 'evidenceQuote', 'V1-V4导联ST段弓背向上抬高0.2-0.4mV', 'startOffset', 265, 'endOffset', 291, 'matchStatus', 'EXACT'),
        JSON_OBJECT('name', '高敏肌钙蛋白I', 'value', '1.85 ng/mL', 'interpretation', '显著升高，提示急性心肌坏死', 'evidenceQuote', '高敏肌钙蛋白I(hs-cTnI) 1.85 ng/mL', 'startOffset', 292, 'endOffset', 320, 'matchStatus', 'EXACT'),
        JSON_OBJECT('name', '空腹血糖', 'value', '11.2 mmol/L', 'interpretation', '血糖控制不佳', 'evidenceQuote', '空腹血糖 11.2 mmol/L', 'startOffset', 327, 'endOffset', 343, 'matchStatus', 'EXACT')
    )
),
JSON_ARRAY(
    JSON_OBJECT('name', '急性ST段抬高型心肌梗死（前壁）', 'confidence', 'HIGH', 'basis', '典型压榨性胸痛伴大汗 + V1-V4 ST段弓背向上抬高 + hs-cTnI显著升高', 'evidenceQuote', 'V1-V4导联ST段弓背向上抬高0.2-0.4mV', 'startOffset', 265, 'endOffset', 291, 'matchStatus', 'EXACT'),
    JSON_OBJECT('name', '高血压病（极高危）与2型糖尿病控制不佳', 'confidence', 'HIGH', 'basis', '长期高血压不规律服药，当前血压168/98mmHg，血糖11.2mmol/L', 'evidenceQuote', '高血压病史10年，平时不规律服药', 'startOffset', 104, 'endOffset', 120, 'matchStatus', 'EXACT')
),
JSON_OBJECT(
    'furtherExams', JSON_ARRAY('立即复查18导联心电图及动态监测肌钙蛋白/BNP', '床旁心脏超声评估室壁运动与心功能', '急查血常规、凝血功能、肝肾功能、电解质及大便潜血'),
    'medicationNotes', JSON_ARRAY('【高危用药警示】患者既往服用阿司匹林致消化道出血，拟用阿司匹林需高度谨慎，请评估替代抗血小板方案及联合质子泵抑制剂(PPI)护胃', '绝对避免青霉素类抗菌药物'),
    'followUp', JSON_ARRAY('立即启动胸痛中心绿色通道评估急诊PCI', '密切监测生命体征、出血征象及血糖波动')
),
72, 2480, NULL, NULL, NULL, 2),

(3002, 1002, 2003, 1, 'MOCK', 'deepseek-chat', 'REVIEWED',
'MEDIUM', '存在阵发性心悸、窦性心动过速伴偶发房早，且合并甲状腺结节史但尚未排查甲状腺功能，需警惕甲亢相关性心律失常。',
'48岁女性，因劳累熬夜后出现阵发性心悸伴轻度头晕1周就诊，无晕厥胸痛。体检心率96次/分，心电图示窦性心动过速伴偶发房性早搏，既往甲状腺结节史2年，建议完善甲状腺功能及24小时动态心电图检查。',
JSON_OBJECT(
    'chiefComplaint', JSON_OBJECT('value', '阵发性心悸伴轻度头晕1周', 'evidenceQuote', '阵发性心悸伴轻度头晕1周', 'startOffset', 3, 'endOffset', 15, 'matchStatus', 'EXACT'),
    'symptoms', JSON_ARRAY(
        JSON_OBJECT('value', '阵发性心慌、心跳加快', 'evidenceQuote', '阵发性心慌、心跳加快', 'startOffset', 34, 'endOffset', 44, 'matchStatus', 'EXACT')
    ),
    'pastHistory', JSON_ARRAY(
        JSON_OBJECT('value', '甲状腺结节随访2年', 'evidenceQuote', '甲状腺结节随访2年', 'startOffset', 76, 'endOffset', 85, 'matchStatus', 'EXACT')
    ),
    'allergyHistory', JSON_OBJECT('value', '无明确过敏史', 'evidenceQuote', '无明确药物及食物过敏史', 'startOffset', 105, 'endOffset', 116, 'matchStatus', 'EXACT'),
    'abnormalIndicators', JSON_ARRAY(
        JSON_OBJECT('name', '心电图', 'value', '窦性心动过速伴偶发房性早搏', 'interpretation', '轻中度心律失常表现', 'evidenceQuote', '窦性心动过速伴偶发房性早搏', 'startOffset', 180, 'endOffset', 193, 'matchStatus', 'EXACT')
    )
),
JSON_ARRAY(
    JSON_OBJECT('name', '阵发性心律失常（窦速伴房早）', 'confidence', 'HIGH', 'basis', '心悸主诉与门诊心电图结果吻合', 'evidenceQuote', '窦性心动过速伴偶发房性早搏', 'startOffset', 180, 'endOffset', 193, 'matchStatus', 'EXACT'),
    JSON_OBJECT('name', '待排甲状腺功能亢进', 'confidence', 'MEDIUM', 'basis', '既往甲状腺结节史合并心动过速，尚未行甲功检查', 'evidenceQuote', '尚未查甲状腺功能', 'startOffset', 206, 'endOffset', 214, 'matchStatus', 'EXACT')
),
JSON_OBJECT(
    'furtherExams', JSON_ARRAY('完善甲状腺功能五项（FT3/FT4/TSH等）', '必要时行24小时动态心电图（Holter）与电解质检查'),
    'medicationNotes', JSON_ARRAY('明确病因前谨慎使用抗心律失常药物，避免咖啡、浓茶等刺激性饮品'),
    'followUp', JSON_ARRAY('规律作息避免熬夜，若出现胸痛或晕厥立即急诊就诊，1周后携甲功结果复诊')
),
92, 1850, 2, '2026-12-26 16:30:00', '同意AI辅助分析结论，已开具甲状腺功能五项及动态心电图检查，嘱患者1周后复诊。', 2);

-- ----------------------------------------------------------------------------
-- 7. 初始化质控问题数据（对应报告 3001 与 3002）
-- ----------------------------------------------------------------------------
INSERT INTO `qc_issue` (`id`, `report_id`, `record_id`, `version_id`, `rule_code`, `issue_source`, `severity`, `title`, `description`, `evidence_quote`, `start_offset`, `end_offset`, `handle_status`, `handle_note`, `handled_by`, `handled_at`) VALUES
(4001, 3001, 1001, 2002, 'QC_ALLERGY_CONFLICT', 'RULE', 'HIGH',
 '疑似过敏/不耐受药物冲突预警',
 '患者档案/病历记录存在“阿司匹林不耐受/曾致消化道出血”，但初步计划中拟予阿司匹林口服，存在高危出血风险，请立即核实调整抗栓方案！',
 '拟予阿司匹林抗血小板', 367, 377, 'OPEN', NULL, NULL, NULL),

(4002, 3001, 1001, 2002, 'QC_HIGH_RISK_RED_FLAG', 'AI', 'HIGH',
 '危急值与高危症状处置时效提醒',
 '病历提示ST段抬高及高敏肌钙蛋白显著升高，未明确记录首次医疗接触(FMC)及心电图完成准确时间节点，建议补充胸痛中心质控时间窗。',
 'V1-V4导联ST段弓背向上抬高0.2-0.4mV', 265, 291, 'OPEN', NULL, NULL, NULL),

(4003, 3001, 1001, 2002, 'QC_FOLLOWUP_INCOMPLETE', 'AI', 'LOW',
 '知情沟通与危重告知记录缺失',
 '高危急诊病历建议补充向患者及家属交代病情危重与介入治疗风险的谈话记录。',
 NULL, -1, -1, 'OPEN', NULL, NULL, NULL),

(4004, 3002, 1002, 2003, 'QC_LAB_MISSING', 'AI', 'LOW',
 '关键鉴别检查结果待完善',
 '患者有甲状腺结节史且伴窦性心动过速，病历尚未包含甲状腺功能检测结果，建议复诊追踪。',
 '尚未查甲状腺功能', 206, 214, 'CONFIRMED', '已开具甲功五项检查单，待结果回报', 2, '2026-12-26 16:28:00');

-- ----------------------------------------------------------------------------
-- 8. 初始化单病历 AI 问答记录（病历 1001 示例对话）
-- ----------------------------------------------------------------------------
INSERT INTO `ai_chat_message` (`id`, `record_id`, `version_id`, `user_id`, `role`, `content`, `source`) VALUES
(5001, 1001, 2002, 2, 'user', '该患者既往服用阿司匹林发生过消化道出血，当前高度怀疑急性心梗，临床用药上需要注意哪些核心风险？', 'MOCK'),
(5002, 1001, 2002, 2, 'assistant', '【临床辅助参考】针对该患者急性ST段抬高型心梗合并既往阿司匹林相关消化道出血史：\n1. **出血风险评估**：需迅速明确上次消化道出血发生时间、部位及目前是否存在活动性出血（急查血红蛋白、大便潜血）。\n2. **抗栓策略权衡**：由心内科与消化科/介入团队共同评估是否采用 P2Y12 受体拮抗剂（如氯吡格雷等）单药或个体化双抗方案，并务必联合质子泵抑制剂（PPI，注意避开与氯吡格雷强相互作用品种如奥美拉唑）护胃。\n3. **禁忌提醒**：患者同时存在青霉素过敏史，后续如需抗感染治疗须避开青霉素类药物。\n（注：具体处方请以执业医师及最新急性冠脉综合征临床指南为准。）', 'MOCK');

-- ----------------------------------------------------------------------------
-- 9. 初始化示例操作日志
-- ----------------------------------------------------------------------------
INSERT INTO `sys_operation_log` (`request_id`, `user_id`, `username`, `module`, `action`, `http_method`, `request_uri`, `request_ip`, `status`, `cost_ms`, `error_msg`) VALUES
('req-20261226-10000001', 2, 'dr_zhang', '认证管理', '用户登录', 'POST', '/api/auth/login', '127.0.0.1', 'SUCCESS', 42, NULL),
('req-20261226-10000002', 2, 'dr_zhang', '病历分析', '发起DeepSeek智能分析', 'POST', '/api/versions/2002/analyses', '127.0.0.1', 'SUCCESS', 2480, NULL),
('req-20261226-10000003', 2, 'dr_zhang', '病历复核', '确认复核归档', 'POST', '/api/reports/3002/review', '127.0.0.1', 'SUCCESS', 35, NULL);
