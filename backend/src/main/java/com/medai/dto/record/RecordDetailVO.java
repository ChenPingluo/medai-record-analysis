package com.medai.dto.record;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 病历详情响应对象（成员 B）。
 *
 * <p>包含 {@link RecordListItemVO} 的全部字段，以及当前版本原文与元信息、患者过敏史/既往史与脱敏患者摘要。</p>
 */
@Data
public class RecordDetailVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 病历主键 ID */
    private Long id;
    /** 病历业务编号 */
    private String recordNo;
    /** 患者 ID */
    private Long patientId;
    /** 患者姓名 */
    private String patientName;
    /** 患者性别 */
    private String patientGender;
    /** 患者年龄 */
    private Integer patientAge;
    /** 主管医生 ID */
    private Long doctorId;
    /** 主管医生姓名 */
    private String doctorName;
    /** 就诊科室 */
    private String department;
    /** 就诊类型 */
    private String visitType;
    /** 就诊日期 */
    private LocalDate visitDate;
    /** 病历标题 */
    private String title;
    /** 当前最新版本 ID */
    private Long currentVersionId;
    /** 当前最新版本号 */
    private Integer currentVersionNo;
    /** 最新有效分析报告 ID */
    private Long latestReportId;
    /** 最新风险等级 */
    private String latestRiskLevel;
    /** 病历状态 */
    private String status;
    /** 更新时间 */
    private LocalDateTime updatedAt;

    /** 当前最新版本完整原文 */
    private String rawContent;
    /** 当前最新版本原文哈希 */
    private String contentHash;
    /** 当前版本来源：MANUAL / FILE_UPLOAD */
    private String sourceType;
    /** 当前版本上传文件名 */
    private String fileName;
    /** 当前版本修订说明 */
    private String changeNote;
    /** 患者过敏史 */
    private String allergyHistory;
    /** 患者既往史 */
    private String pastHistory;
    /** 患者建档人 ID */
    private Long creatorId;
    /** 患者简要信息（手机号与身份证已脱敏） */
    private PatientBrief patient;

    /**
     * 病历详情内嵌的患者简要信息。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PatientBrief implements Serializable {

        private static final long serialVersionUID = 1L;

        /** 患者主键 ID */
        private Long id;
        /** 患者姓名 */
        private String name;
        /** 性别 */
        private String gender;
        /** 年龄 */
        private Integer age;
        /** 脱敏手机号 */
        private String phone;
        /** 脱敏身份证号 */
        private String idCard;
        /** 过敏史 */
        private String allergyHistory;
        /** 既往史 */
        private String pastHistory;
    }
}
