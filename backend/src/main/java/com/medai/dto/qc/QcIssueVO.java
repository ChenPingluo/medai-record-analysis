package com.medai.dto.qc;

import com.medai.entity.QcIssue;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 质控问题视图对象（成员 D，供质控清单查询与处置响应返回）。
 */
@Data
public class QcIssueVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Long reportId;
    private Long recordId;
    private Long versionId;
    private String ruleCode;
    private String issueSource;
    private String severity;
    private String title;
    private String description;
    private String evidenceQuote;
    private Integer startOffset;
    private Integer endOffset;
    private String handleStatus;
    private String handleNote;
    private Long handledBy;
    private LocalDateTime handledAt;
    private LocalDateTime createdAt;

    /**
     * 将质控问题实体转换为视图对象（null 安全）。
     *
     * @param issue 质控问题实体
     * @return 质控问题 VO，入参为 null 时返回 null
     */
    public static QcIssueVO from(QcIssue issue) {
        if (issue == null) {
            return null;
        }
        QcIssueVO vo = new QcIssueVO();
        vo.setId(issue.getId());
        vo.setReportId(issue.getReportId());
        vo.setRecordId(issue.getRecordId());
        vo.setVersionId(issue.getVersionId());
        vo.setRuleCode(issue.getRuleCode());
        vo.setIssueSource(issue.getIssueSource());
        vo.setSeverity(issue.getSeverity());
        vo.setTitle(issue.getTitle());
        vo.setDescription(issue.getDescription());
        vo.setEvidenceQuote(issue.getEvidenceQuote());
        vo.setStartOffset(issue.getStartOffset());
        vo.setEndOffset(issue.getEndOffset());
        vo.setHandleStatus(issue.getHandleStatus());
        vo.setHandleNote(issue.getHandleNote());
        vo.setHandledBy(issue.getHandledBy());
        vo.setHandledAt(issue.getHandledAt());
        vo.setCreatedAt(issue.getCreatedAt());
        return vo;
    }
}
