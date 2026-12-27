package com.medai.dto.record;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 病历版本响应对象（成员 B）。
 *
 * <p>id 与 versionId 均赋版本主键 ID，兼容前端版本下拉与版本时间轴读取。</p>
 */
@Data
public class RecordVersionVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 版本主键 ID（同 versionId） */
    private Long id;
    /** 版本主键 ID（同 id） */
    private Long versionId;
    /** 所属病历 ID */
    private Long recordId;
    /** 版本号 */
    private Integer versionNo;
    /** 完整病历原文 */
    private String rawContent;
    /** 原文 SHA-256 摘要 */
    private String contentHash;
    /** 来源：MANUAL / FILE_UPLOAD */
    private String sourceType;
    /** 上传原文件名 */
    private String fileName;
    /** 版本修订说明 */
    private String changeNote;
    /** 创建人 ID */
    private Long createdBy;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 该版本是否存在分析报告 */
    private Boolean hasReport;
    /** 报告 ID（优先最新非 SUPERSEDED 报告，否则最新报告；无报告为 null） */
    private Long reportId;
    /** 最新报告 ID（取值规则同 reportId） */
    private Long latestReportId;
}
