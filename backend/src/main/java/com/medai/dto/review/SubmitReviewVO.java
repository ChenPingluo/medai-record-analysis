package com.medai.dto.review;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 复核归档响应视图对象（成员 D）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SubmitReviewVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long reportId;
    private Long recordId;
    /** 归档后报告/病历状态，固定为 REVIEWED */
    private String status;
    private LocalDateTime reviewedAt;
}
