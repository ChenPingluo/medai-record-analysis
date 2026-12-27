package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 病历版本实体（对应表 medical_record_version，不可物理覆盖，修改生成新版本号）。
 */
@Data
@TableName("medical_record_version")
public class MedicalRecordVersion implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 版本主键 ID（即 versionId） */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 所属病历 ID */
    private Long recordId;
    /** 版本号（同一病历内从 1 递增） */
    private Integer versionNo;
    /** 完整病历原文（原文溯源下标基于此字段） */
    private String rawContent;
    /** 原文 SHA-256 摘要（64 位小写十六进制） */
    private String contentHash;
    /** 来源：MANUAL / FILE_UPLOAD */
    private String sourceType;
    /** 上传原文件名 */
    private String fileName;
    /** 版本修订说明 */
    private String changeNote;
    /** 创建/修订人 ID */
    private Long createdBy;
    /** 创建时间 */
    private LocalDateTime createdAt;
}
