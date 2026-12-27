package com.medai.dto.review;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 医生人工修正与复核归档请求 DTO（成员 D）。
 *
 * <p>revisedStructured 为任意 JSON 对象（如 finalDiagnosis / riskLevelOverride / clinicalNotes），
 * 由 Jackson 反序列化为 Map/List 后独立序列化存入 revised_structured_json，绝不覆盖 AI 原始 structured_json。</p>
 */
@Data
public class SubmitReviewReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 医生复核意见（最长 2000 字） */
    @Size(max = 2000, message = "医生复核意见最长2000字")
    private String doctorComment;

    /** 医生人工修正的结构化内容（JSON 对象/数组/字符串等任意合法 JSON） */
    private Object revisedStructured;
}
