package com.medai.dto.chat;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 发送追问成功响应 VO（对齐 docs/05 §4.3）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatReplyVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 用户提问消息 ID */
    private Long userMessageId;
    /** AI 助手回复消息 ID */
    private Long assistantMessageId;
    /** AI 回复文本内容 */
    private String answer;
    /** 回复来源：REAL / MOCK */
    private String source;
    /** 回复生成时间 */
    private LocalDateTime createdAt;
    /** 本次问答基于的病历版本 ID */
    private Long versionId;
    /** 本次问答基于的病历版本号 */
    private Integer versionNo;
    /** 本次问答生效模型名 */
    private String modelName;
    /** 模型来源编码：TEMPLATE / ENV / DEFAULT */
    private String modelSource;
    /** 模型来源中文说明 */
    private String modelSourceLabel;

    /** 兼容既有 5 参数构造签名。 */
    public ChatReplyVO(Long userMessageId, Long assistantMessageId, String answer,
                       String source, LocalDateTime createdAt) {
        this(userMessageId, assistantMessageId, answer, source, createdAt, null, null, null, null, null);
    }
}
