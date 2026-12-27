-- ============================================================================
-- 基于 Spring Boot + DeepSeek 的智能病历分析系统 —— 数据库建表脚本
-- MySQL 8.0+ | InnoDB | utf8mb4_0900_ai_ci
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `med_ai_db`
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE `med_ai_db`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------------------------------------------------------
-- 1. sys_user (系统用户表 - 成员 A)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户主键ID',
    `username`      VARCHAR(50)     NOT NULL COMMENT '登录账号',
    `password_hash` VARCHAR(100)    NOT NULL COMMENT 'BCrypt密码哈希',
    `real_name`     VARCHAR(50)     NOT NULL COMMENT '真实姓名',
    `department`    VARCHAR(50)     NOT NULL DEFAULT '全科' COMMENT '所属科室',
    `title`         VARCHAR(50)     NULL     DEFAULT '主治医师' COMMENT '职称',
    `phone`         VARCHAR(20)     NULL     COMMENT '联系电话',
    `role`          VARCHAR(20)     NOT NULL DEFAULT 'DOCTOR' COMMENT '角色: ADMIN/DOCTOR',
    `status`        TINYINT         NOT NULL DEFAULT 1 COMMENT '状态: 1启用 0禁用',
    `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sys_user_username` (`username`),
    KEY `idx_sys_user_role_status` (`role`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统用户表';

-- ----------------------------------------------------------------------------
-- 2. sys_operation_log (系统操作与异常日志表 - 成员 A)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_operation_log`;
CREATE TABLE `sys_operation_log` (
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '日志ID',
    `request_id`  VARCHAR(64)     NOT NULL COMMENT '请求追踪ID',
    `user_id`     BIGINT UNSIGNED NULL     COMMENT '操作人ID',
    `username`    VARCHAR(50)     NULL     COMMENT '操作人账号',
    `module`      VARCHAR(50)     NOT NULL COMMENT '功能模块',
    `action`      VARCHAR(100)    NOT NULL COMMENT '操作描述',
    `http_method` VARCHAR(10)     NOT NULL COMMENT 'HTTP方法',
    `request_uri` VARCHAR(255)    NOT NULL COMMENT '请求URI',
    `request_ip`  VARCHAR(64)     NULL     COMMENT '客户端IP',
    `status`      VARCHAR(20)     NOT NULL COMMENT '结果状态: SUCCESS/FAIL',
    `cost_ms`     INT             NOT NULL DEFAULT 0 COMMENT '耗时(毫秒)',
    `error_msg`   VARCHAR(1000)   NULL     COMMENT '异常摘要',
    `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
    PRIMARY KEY (`id`),
    KEY `idx_op_log_created_at` (`created_at`),
    KEY `idx_op_log_user_status` (`username`, `status`),
    KEY `idx_op_log_request_id` (`request_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统操作与异常日志表';

-- ----------------------------------------------------------------------------
-- 3. patient_info (患者档案表 - 成员 B)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `patient_info`;
CREATE TABLE `patient_info` (
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '患者主键ID',
    `patient_no`      VARCHAR(32)     NOT NULL COMMENT '患者业务编号',
    `name`            VARCHAR(50)     NOT NULL COMMENT '患者姓名',
    `gender`          VARCHAR(10)     NOT NULL DEFAULT 'UNKNOWN' COMMENT '性别: MALE/FEMALE/UNKNOWN',
    `age`             INT             NOT NULL DEFAULT 0 COMMENT '年龄',
    `phone`           VARCHAR(20)     NULL     COMMENT '联系电话',
    `id_card`         VARCHAR(32)     NULL     COMMENT '身份证号',
    `allergy_history` VARCHAR(500)    NULL     DEFAULT '无明确过敏史' COMMENT '过敏史',
    `past_history`    VARCHAR(1000)   NULL     COMMENT '既往病史备注',
    `creator_id`      BIGINT UNSIGNED NOT NULL COMMENT '建档医生ID',
    `deleted`         TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1已删除',
    `created_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_patient_no` (`patient_no`),
    KEY `idx_patient_creator_name` (`creator_id`, `name`),
    KEY `idx_patient_phone` (`phone`),
    CONSTRAINT `fk_patient_creator` FOREIGN KEY (`creator_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='患者档案表';

-- ----------------------------------------------------------------------------
-- 4. medical_record (病历主表 - 成员 B)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `medical_record`;
CREATE TABLE `medical_record` (
    `id`                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '病历主键ID',
    `record_no`          VARCHAR(32)     NOT NULL COMMENT '病历编号',
    `patient_id`         BIGINT UNSIGNED NOT NULL COMMENT '患者ID',
    `doctor_id`          BIGINT UNSIGNED NOT NULL COMMENT '主管医生ID',
    `department`         VARCHAR(50)     NOT NULL COMMENT '就诊科室',
    `visit_type`         VARCHAR(20)     NOT NULL DEFAULT 'OUTPATIENT' COMMENT '就诊类型: OUTPATIENT/INPATIENT/EMERGENCY',
    `visit_date`         DATE            NOT NULL COMMENT '就诊日期',
    `title`              VARCHAR(120)    NOT NULL COMMENT '病历标题',
    `current_version_id` BIGINT UNSIGNED NULL     COMMENT '当前最新版本ID',
    `current_version_no` INT             NOT NULL DEFAULT 1 COMMENT '当前最新版本号',
    `latest_report_id`   BIGINT UNSIGNED NULL     COMMENT '最新有效分析报告ID',
    `latest_risk_level`  VARCHAR(20)     NULL     COMMENT '最新风险等级: LOW/MEDIUM/HIGH',
    `status`             VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT '状态: DRAFT/ANALYZING/PENDING_REVIEW/REVIEWED/FAILED',
    `deleted`            TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常 1已删除',
    `created_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_record_no` (`record_no`),
    KEY `idx_record_doctor_status` (`doctor_id`, `status`, `created_at`),
    KEY `idx_record_patient` (`patient_id`),
    KEY `idx_record_dept_risk` (`department`, `latest_risk_level`),
    CONSTRAINT `fk_record_patient` FOREIGN KEY (`patient_id`) REFERENCES `patient_info` (`id`),
    CONSTRAINT `fk_record_doctor` FOREIGN KEY (`doctor_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='病历主表';

-- ----------------------------------------------------------------------------
-- 5. medical_record_version (病历版本表 - 成员 B)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `medical_record_version`;
CREATE TABLE `medical_record_version` (
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '版本主键ID(versionId)',
    `record_id`    BIGINT UNSIGNED NOT NULL COMMENT '所属病历ID',
    `version_no`   INT             NOT NULL DEFAULT 1 COMMENT '版本号(从1递增)',
    `raw_content`  LONGTEXT        NOT NULL COMMENT '病历原文',
    `content_hash` CHAR(64)        NOT NULL COMMENT '原文SHA-256摘要',
    `source_type`  VARCHAR(20)     NOT NULL DEFAULT 'MANUAL' COMMENT '来源: MANUAL/FILE_UPLOAD',
    `file_name`    VARCHAR(255)    NULL     COMMENT '上传原文件名',
    `change_note`  VARCHAR(255)    NULL     DEFAULT '初始录入' COMMENT '版本修订说明',
    `created_by`   BIGINT UNSIGNED NOT NULL COMMENT '创建人ID',
    `created_at`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_record_version` (`record_id`, `version_no`),
    KEY `idx_version_hash` (`record_id`, `content_hash`),
    CONSTRAINT `fk_version_record` FOREIGN KEY (`record_id`) REFERENCES `medical_record` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='病历版本表';

-- ----------------------------------------------------------------------------
-- 6. prompt_template (AI 提示词模板表 - 成员 C)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `prompt_template`;
CREATE TABLE `prompt_template` (
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '模板主键ID',
    `template_code` VARCHAR(50)     NOT NULL COMMENT '模板编码',
    `name`          VARCHAR(100)    NOT NULL COMMENT '模板名称',
    `system_prompt` TEXT            NOT NULL COMMENT '系统提示词内容',
    `model_name`    VARCHAR(50)     NOT NULL DEFAULT 'deepseek-chat' COMMENT '默认模型名称',
    `temperature`   DECIMAL(3,2)    NOT NULL DEFAULT 0.20 COMMENT '采样温度',
    `is_default`    TINYINT         NOT NULL DEFAULT 0 COMMENT '是否默认模板: 1是 0否',
    `status`        TINYINT         NOT NULL DEFAULT 1 COMMENT '状态: 1启用 0禁用',
    `updated_by`    BIGINT UNSIGNED NULL     COMMENT '最后修改人ID',
    `created_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_template_code` (`template_code`),
    KEY `idx_template_default` (`is_default`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI提示词模板表';

-- ----------------------------------------------------------------------------
-- 7. analysis_report (AI 分析与复核报告表 - 成员 C 生成, 成员 D 复核)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `analysis_report`;
CREATE TABLE `analysis_report` (
    `id`                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '报告主键ID(reportId)',
    `record_id`               BIGINT UNSIGNED NOT NULL COMMENT '病历ID',
    `version_id`              BIGINT UNSIGNED NOT NULL COMMENT '病历版本ID',
    `template_id`             BIGINT UNSIGNED NULL     COMMENT 'Prompt模板ID',
    `source`                  VARCHAR(20)     NOT NULL DEFAULT 'REAL' COMMENT '来源: REAL/MOCK',
    `model_name`              VARCHAR(50)     NOT NULL DEFAULT 'deepseek-chat' COMMENT '模型名称',
    `status`                  VARCHAR(20)     NOT NULL DEFAULT 'PENDING_REVIEW' COMMENT '状态: PENDING_REVIEW/REVIEWED/SUPERSEDED',
    `risk_level`              VARCHAR(20)     NOT NULL DEFAULT 'LOW' COMMENT '风险等级: LOW/MEDIUM/HIGH',
    `risk_reason`             VARCHAR(500)    NULL     COMMENT '风险判定依据',
    `summary`                 TEXT            NOT NULL COMMENT '病情摘要',
    `structured_json`         JSON            NOT NULL COMMENT '结构化抽取JSON(含原文偏移溯源)',
    `diagnosis_json`          JSON            NOT NULL COMMENT '疑似诊断JSON',
    `suggestions_json`        JSON            NOT NULL COMMENT '检查与治疗建议JSON',
    `qc_summary_score`        INT             NOT NULL DEFAULT 100 COMMENT '质控评分(0-100)',
    `raw_ai_response`         LONGTEXT        NULL     COMMENT 'AI原始输出',
    `duration_ms`             INT             NOT NULL DEFAULT 0 COMMENT '分析耗时(毫秒)',
    `reviewed_by`             BIGINT UNSIGNED NULL     COMMENT '复核医生ID',
    `reviewed_at`             DATETIME        NULL     COMMENT '复核时间',
    `doctor_comment`          TEXT            NULL     COMMENT '医生复核意见',
    `revised_structured_json` JSON            NULL     COMMENT '医生人工修正后的结构化内容',
    `created_by`              BIGINT UNSIGNED NOT NULL COMMENT '触发分析用户ID',
    `created_at`              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at`              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_report_record_created` (`record_id`, `created_at`),
    KEY `idx_report_version` (`version_id`, `status`),
    KEY `idx_report_risk_status` (`risk_level`, `status`),
    CONSTRAINT `fk_report_record` FOREIGN KEY (`record_id`) REFERENCES `medical_record` (`id`),
    CONSTRAINT `fk_report_version` FOREIGN KEY (`version_id`) REFERENCES `medical_record_version` (`id`),
    CONSTRAINT `fk_report_template` FOREIGN KEY (`template_id`) REFERENCES `prompt_template` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI分析与复核报告表';

-- ----------------------------------------------------------------------------
-- 8. qc_issue (病历质控问题表 - 成员 D)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `qc_issue`;
CREATE TABLE `qc_issue` (
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '质控问题ID',
    `report_id`      BIGINT UNSIGNED NOT NULL COMMENT '关联报告ID',
    `record_id`      BIGINT UNSIGNED NOT NULL COMMENT '关联病历ID',
    `version_id`     BIGINT UNSIGNED NOT NULL COMMENT '关联版本ID',
    `rule_code`      VARCHAR(50)     NOT NULL COMMENT '质控规则编码',
    `issue_source`   VARCHAR(20)     NOT NULL DEFAULT 'RULE' COMMENT '来源: RULE/AI',
    `severity`       VARCHAR(20)     NOT NULL DEFAULT 'MEDIUM' COMMENT '严重度: HIGH/MEDIUM/LOW',
    `title`          VARCHAR(120)    NOT NULL COMMENT '问题标题',
    `description`    VARCHAR(500)    NOT NULL COMMENT '缺陷说明与整改建议',
    `evidence_quote` VARCHAR(300)    NULL     COMMENT '关联原文摘录',
    `start_offset`   INT             NULL     DEFAULT -1 COMMENT '原文起始偏移(-1表示未定位)',
    `end_offset`     INT             NULL     DEFAULT -1 COMMENT '原文结束偏移',
    `handle_status`  VARCHAR(20)     NOT NULL DEFAULT 'OPEN' COMMENT '处置状态: OPEN/CONFIRMED/IGNORED/FIXED',
    `handle_note`    VARCHAR(300)    NULL     COMMENT '医生处置备注',
    `handled_by`     BIGINT UNSIGNED NULL     COMMENT '处置人ID',
    `handled_at`     DATETIME        NULL     COMMENT '处置时间',
    `created_at`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_qc_report` (`report_id`, `severity`),
    KEY `idx_qc_record_status` (`record_id`, `handle_status`),
    CONSTRAINT `fk_qc_report` FOREIGN KEY (`report_id`) REFERENCES `analysis_report` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='病历质控问题表';

-- ----------------------------------------------------------------------------
-- 9. ai_chat_message (单病历 AI 问答记录表 - 成员 C)
-- ----------------------------------------------------------------------------
DROP TABLE IF EXISTS `ai_chat_message`;
CREATE TABLE `ai_chat_message` (
    `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '消息ID',
    `record_id`  BIGINT UNSIGNED NOT NULL COMMENT '关联病历ID',
    `version_id` BIGINT UNSIGNED NOT NULL COMMENT '关联病历版本ID',
    `user_id`    BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `role`       VARCHAR(20)     NOT NULL COMMENT '角色: user/assistant',
    `content`    TEXT            NOT NULL COMMENT '对话内容',
    `source`     VARCHAR(20)     NOT NULL DEFAULT 'REAL' COMMENT '来源: REAL/MOCK',
    `created_at` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_chat_record_user` (`record_id`, `user_id`, `created_at`),
    CONSTRAINT `fk_chat_record` FOREIGN KEY (`record_id`) REFERENCES `medical_record` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='单病历AI问答记录表';

SET FOREIGN_KEY_CHECKS = 1;
