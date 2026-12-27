package com.medai.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 发送病历上下文追问请求 DTO（对齐 docs/05 §4.3）。
 */
@Data
public class SendChatReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 指定病历版本 ID（可选，为空时使用病历当前最新版本） */
    private Long versionId;

    /** 提问内容（必填，最长 500 字） */
    @NotBlank(message = "提问内容不能为空")
    @Size(max = 500, message = "提问内容最长500字")
    private String question;
}
