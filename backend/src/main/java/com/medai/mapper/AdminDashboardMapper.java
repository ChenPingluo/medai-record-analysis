package com.medai.mapper;

import com.medai.dto.admin.vo.AdminDashboardVO;
import lombok.Data;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 后台管理总控台聚合统计 Mapper（纯 SQL COUNT / SUM / AVG / GROUP BY 与最小列投影）。
 *
 * <p>严禁全量载入病历原文、报告 JSON、AI 原始输出或聊天正文；
 * 患者与病历指标分别聚合后在 Service 层合并，避免一对多 JOIN 重复计数。</p>
 */
@Mapper
public interface AdminDashboardMapper {

    /** 与 AnalysisReportMetrics 一致，手工预置的 MOCK 数值不参与均值。 */
    String MEASURED_REPORT = "(ar.source <> 'MOCK' OR LENGTH(TRIM(ar.raw_ai_response)) > 0)";

    /**
     * 汇总系统用户各角色及启停状态人数。
     *
     * @return 用户统计投影行
     */
    @Select("SELECT COUNT(*) AS total_users, "
            + "COALESCE(SUM(CASE WHEN role = 'DOCTOR' THEN 1 ELSE 0 END), 0) AS total_doctors, "
            + "COALESCE(SUM(CASE WHEN role = 'DOCTOR' AND status = 1 THEN 1 ELSE 0 END), 0) AS active_doctors, "
            + "COALESCE(SUM(CASE WHEN status = 0 THEN 1 ELSE 0 END), 0) AS disabled_users, "
            + "COALESCE(SUM(CASE WHEN role = 'ADMIN' THEN 1 ELSE 0 END), 0) AS admin_count "
            + "FROM sys_user")
    UserCountRow selectUserCounts();

    /**
     * 汇总在用与回收站患者数量（绕过 @TableLogic 统计真实行数）。
     *
     * @return 患者数量投影行
     */
    @Select("SELECT COALESCE(SUM(CASE WHEN deleted = 0 THEN 1 ELSE 0 END), 0) AS total_patients, "
            + "COALESCE(SUM(CASE WHEN deleted = 1 THEN 1 ELSE 0 END), 0) AS deleted_patients "
            + "FROM patient_info")
    PatientCountRow selectPatientCounts();

    /**
     * 汇总在用、已归档、待复核及回收站病历数量（绕过 @TableLogic 统计真实行数）。
     *
     * @return 病历数量投影行
     */
    @Select("SELECT COALESCE(SUM(CASE WHEN deleted = 0 THEN 1 ELSE 0 END), 0) AS total_records, "
            + "COALESCE(SUM(CASE WHEN deleted = 0 AND status = 'REVIEWED' THEN 1 ELSE 0 END), 0) AS reviewed_records, "
            + "COALESCE(SUM(CASE WHEN deleted = 0 AND status = 'PENDING_REVIEW' THEN 1 ELSE 0 END), 0) AS pending_review_records, "
            + "COALESCE(SUM(CASE WHEN deleted = 1 THEN 1 ELSE 0 END), 0) AS deleted_records "
            + "FROM medical_record")
    RecordCountRow selectRecordCounts();

    /**
     * 计算全院当前版本有效报告平均质控分（与 StatsServiceImpl 口径完全一致）。
     *
     * @return 平均质控分（保留 1 位小数）；无有效报告时返回 null
     */
    @Select("SELECT ROUND(AVG(ar.qc_summary_score), 1) "
            + "FROM medical_record mr "
            + "JOIN analysis_report ar "
            + "  ON ar.id = mr.latest_report_id "
            + " AND ar.record_id = mr.id "
            + " AND ar.version_id = mr.current_version_id "
            + " AND ar.status <> 'SUPERSEDED' "
            + "WHERE mr.deleted = 0 "
            + "  AND mr.status <> 'DRAFT' "
            + "  AND ar.qc_summary_score IS NOT NULL AND " + MEASURED_REPORT)
    Double selectGlobalAvgQcScore();

    /**
     * 统计累计落库分析报告总数（含历史报告及已删病历报告）。
     *
     * @return 分析报告总条数
     */
    @Select("SELECT COUNT(*) FROM analysis_report")
    long countTotalAnalyses();

    /**
     * 统计指定左闭右开时间窗口内的分析报告产量、来源分布与平均耗时。
     *
     * @param startTime 窗口起始时间（含）
     * @param endTime   窗口结束时间（不含）
     * @return 近 7 日分析统计投影行
     */
    @Select("SELECT COUNT(*) AS recent7d_analyses, "
            + "COALESCE(SUM(CASE WHEN source = 'REAL' THEN 1 ELSE 0 END), 0) AS real_analysis_count, "
            + "COALESCE(SUM(CASE WHEN source = 'MOCK' THEN 1 ELSE 0 END), 0) AS mock_analysis_count, "
            + "ROUND(AVG(CASE WHEN " + MEASURED_REPORT + " THEN duration_ms END), 0) AS avg_duration_ms "
            + "FROM analysis_report ar "
            + "WHERE created_at >= #{startTime} AND created_at < #{endTime}")
    RecentAnalysisStatsRow selectRecentAnalysisStats(@Param("startTime") LocalDateTime startTime,
                                                     @Param("endTime") LocalDateTime endTime);

    /**
     * 统计 AI 问答消息累计条数与近 7 日条数（用户与助手各计一条）。
     *
     * @param startTime 窗口起始时间（含）
     * @param endTime   窗口结束时间（不含）
     * @return AI 问答统计投影行
     */
    @Select("SELECT COUNT(*) AS total_chat_messages, "
            + "COALESCE(SUM(CASE WHEN created_at >= #{startTime} AND created_at < #{endTime} THEN 1 ELSE 0 END), 0) "
            + "  AS recent7d_chat_messages "
            + "FROM ai_chat_message")
    ChatStatsRow selectChatStats(@Param("startTime") LocalDateTime startTime,
                                 @Param("endTime") LocalDateTime endTime);

    /**
     * 统计指定时间窗口内操作日志总数与失败日志数。
     *
     * @param startTime 窗口起始时间（含）
     * @param endTime   窗口结束时间（不含）
     * @return 操作日志统计投影行
     */
    @Select("SELECT COUNT(*) AS recent7d_log_count, "
            + "COALESCE(SUM(CASE WHEN status = 'FAIL' THEN 1 ELSE 0 END), 0) AS recent7d_fail_count "
            + "FROM sys_operation_log "
            + "WHERE created_at >= #{startTime} AND created_at < #{endTime}")
    LogStatsRow selectRecentLogStats(@Param("startTime") LocalDateTime startTime,
                                     @Param("endTime") LocalDateTime endTime);

    /**
     * 按未删除病历科室分组统计病历量、待复核、已归档、高风险数及有效报告平均质控分。
     *
     * @return 科室统计原始投影列表（按 record_count DESC, department ASC 排序）
     */
    @Select("SELECT mr.department, "
            + "COUNT(*) AS record_count, "
            + "COALESCE(SUM(CASE WHEN mr.status = 'PENDING_REVIEW' THEN 1 ELSE 0 END), 0) AS pending_review_count, "
            + "COALESCE(SUM(CASE WHEN mr.status = 'REVIEWED' THEN 1 ELSE 0 END), 0) AS reviewed_count, "
            + "COALESCE(SUM(CASE WHEN ar.id IS NOT NULL AND ar.risk_level = 'HIGH' THEN 1 ELSE 0 END), 0) AS high_risk_count, "
            + "ROUND(AVG(CASE WHEN " + MEASURED_REPORT + " THEN ar.qc_summary_score ELSE NULL END), 1) AS avg_qc_score "
            + "FROM medical_record mr "
            + "LEFT JOIN analysis_report ar "
            + "  ON mr.status <> 'DRAFT' "
            + " AND ar.id = mr.latest_report_id "
            + " AND ar.record_id = mr.id "
            + " AND ar.version_id = mr.current_version_id "
            + " AND ar.status <> 'SUPERSEDED' "
            + "WHERE mr.deleted = 0 "
            + "  AND mr.department IS NOT NULL "
            + "  AND TRIM(mr.department) <> '' "
            + "GROUP BY mr.department "
            + "ORDER BY record_count DESC, mr.department ASC")
    List<DeptQcRawRow> selectDepartmentQcStats();

    /**
     * 统计当前版本有效报告的高频质控缺陷 TOP 6（按来源、规则编码、标题、严重度四列联合分组）。
     *
     * @return 高频缺陷 TOP 6 列表
     */
    @Select("SELECT qi.rule_code, qi.title, qi.issue_source, qi.severity, "
            + "COUNT(*) AS total_count, "
            + "COALESCE(SUM(CASE WHEN qi.handle_status = 'OPEN' THEN 1 ELSE 0 END), 0) AS open_count "
            + "FROM qc_issue qi "
            + "JOIN analysis_report ar "
            + "  ON ar.id = qi.report_id "
            + " AND ar.status <> 'SUPERSEDED' "
            + "JOIN medical_record mr "
            + "  ON mr.id = ar.record_id "
            + " AND mr.deleted = 0 "
            + " AND mr.status <> 'DRAFT' "
            + " AND mr.latest_report_id = ar.id "
            + " AND mr.current_version_id = ar.version_id "
            + "GROUP BY qi.issue_source, qi.rule_code, qi.title, qi.severity "
            + "ORDER BY total_count DESC, qi.issue_source ASC, qi.rule_code ASC, qi.title ASC, qi.severity ASC "
            + "LIMIT 6")
    List<AdminDashboardVO.TopQcIssueItem> selectTopQcIssues();

    /**
     * 按日汇总时间窗口内的分析报告生成数。
     *
     * @param startTime 窗口起始时间（含）
     * @param endTime   窗口结束时间（不含）
     * @return 每日计数列表
     */
    @Select("SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS stat_date, COUNT(*) AS cnt "
            + "FROM analysis_report "
            + "WHERE created_at >= #{startTime} AND created_at < #{endTime} "
            + "GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d')")
    List<DailyCountRow> selectDailyAnalysisTrend(@Param("startTime") LocalDateTime startTime,
                                                 @Param("endTime") LocalDateTime endTime);

    /**
     * 按日汇总时间窗口内的 AI 问答消息数。
     *
     * @param startTime 窗口起始时间（含）
     * @param endTime   窗口结束时间（不含）
     * @return 每日计数列表
     */
    @Select("SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS stat_date, COUNT(*) AS cnt "
            + "FROM ai_chat_message "
            + "WHERE created_at >= #{startTime} AND created_at < #{endTime} "
            + "GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d')")
    List<DailyCountRow> selectDailyChatTrend(@Param("startTime") LocalDateTime startTime,
                                             @Param("endTime") LocalDateTime endTime);

    /**
     * 按日汇总时间窗口内的失败操作日志数。
     *
     * @param startTime 窗口起始时间（含）
     * @param endTime   窗口结束时间（不含）
     * @return 每日计数列表
     */
    @Select("SELECT DATE_FORMAT(created_at, '%Y-%m-%d') AS stat_date, COUNT(*) AS cnt "
            + "FROM sys_operation_log "
            + "WHERE status = 'FAIL' AND created_at >= #{startTime} AND created_at < #{endTime} "
            + "GROUP BY DATE_FORMAT(created_at, '%Y-%m-%d')")
    List<DailyCountRow> selectDailyFailLogTrend(@Param("startTime") LocalDateTime startTime,
                                                @Param("endTime") LocalDateTime endTime);

    /**
     * 查询全部医生基础信息（含停用账号，排除密码等敏感字段）。
     *
     * @return 医生基础列表
     */
    @Select("SELECT id AS user_id, username, real_name, department, status "
            + "FROM sys_user "
            + "WHERE role = 'DOCTOR' "
            + "ORDER BY id ASC")
    List<DoctorBaseRow> selectAllDoctors();

    /**
     * 按归属医生分组统计在用患者数（独立聚合防 JOIN 重复计数）。
     *
     * @return 各医生在用患者数列表
     */
    @Select("SELECT creator_id AS doctor_id, COUNT(*) AS patient_count "
            + "FROM patient_info "
            + "WHERE deleted = 0 "
            + "GROUP BY creator_id")
    List<DoctorPatientCountRow> selectActivePatientCountsByDoctor();

    /**
     * 按当前主管医生分组统计在用病历数、已归档数及有效报告平均质控分。
     *
     * @return 各医生在用病历统计列表
     */
    @Select("SELECT mr.doctor_id, "
            + "COUNT(*) AS record_count, "
            + "COALESCE(SUM(CASE WHEN mr.status = 'REVIEWED' THEN 1 ELSE 0 END), 0) AS reviewed_count, "
            + "ROUND(AVG(CASE WHEN " + MEASURED_REPORT + " THEN ar.qc_summary_score ELSE NULL END), 1) AS avg_qc_score "
            + "FROM medical_record mr "
            + "LEFT JOIN analysis_report ar "
            + "  ON mr.status <> 'DRAFT' "
            + " AND ar.id = mr.latest_report_id "
            + " AND ar.record_id = mr.id "
            + " AND ar.version_id = mr.current_version_id "
            + " AND ar.status <> 'SUPERSEDED' "
            + "WHERE mr.deleted = 0 "
            + "GROUP BY mr.doctor_id")
    List<DoctorRecordStatsRow> selectActiveRecordStatsByDoctor();

    /**
     * 查询最新 8 条失败操作日志（仅投影速览所需字段）。
     *
     * @return 最新失败日志列表
     */
    @Select("SELECT id, request_id, username, module, action, http_method, request_uri, "
            + "status, cost_ms, error_msg, created_at "
            + "FROM sys_operation_log "
            + "WHERE status = 'FAIL' "
            + "ORDER BY created_at DESC, id DESC "
            + "LIMIT 8")
    List<AdminDashboardVO.RecentFailLogItem> selectRecentFailLogs();

    /** 用户统计聚合投影。 */
    @Data
    class UserCountRow {
        private long totalUsers;
        private long totalDoctors;
        private long activeDoctors;
        private long disabledUsers;
        private long adminCount;
    }

    /** 患者统计聚合投影。 */
    @Data
    class PatientCountRow {
        private long totalPatients;
        private long deletedPatients;
    }

    /** 病历统计聚合投影。 */
    @Data
    class RecordCountRow {
        private long totalRecords;
        private long reviewedRecords;
        private long pendingReviewRecords;
        private long deletedRecords;
    }

    /** 近 7 日分析报告聚合投影。 */
    @Data
    class RecentAnalysisStatsRow {
        private long recent7dAnalyses;
        private long realAnalysisCount;
        private long mockAnalysisCount;
        private Integer avgDurationMs;
    }

    /** AI 问答消息聚合投影。 */
    @Data
    class ChatStatsRow {
        private long totalChatMessages;
        private long recent7dChatMessages;
    }

    /** 操作日志失败占比聚合投影。 */
    @Data
    class LogStatsRow {
        private long recent7dLogCount;
        private long recent7dFailCount;
    }

    /** 科室质控原始聚合投影。 */
    @Data
    class DeptQcRawRow {
        private String department;
        private long recordCount;
        private long pendingReviewCount;
        private long reviewedCount;
        private long highRiskCount;
        private Double avgQcScore;
    }

    /** 按日计数投影。 */
    @Data
    class DailyCountRow {
        private String statDate;
        private long cnt;
    }

    /** 医生基础信息投影。 */
    @Data
    class DoctorBaseRow {
        private Long userId;
        private String username;
        private String realName;
        private String department;
        private Integer status;
    }

    /** 医生在用患者数投影。 */
    @Data
    class DoctorPatientCountRow {
        private Long doctorId;
        private long patientCount;
    }

    /** 医生在用病历统计投影。 */
    @Data
    class DoctorRecordStatsRow {
        private Long doctorId;
        private long recordCount;
        private long reviewedCount;
        private Double avgQcScore;
    }
}
