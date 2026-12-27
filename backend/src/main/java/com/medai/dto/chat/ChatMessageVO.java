package com.medai.dto.chat;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 病历问答历史消息 VO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessageVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Long recordId;
    private Long versionId;
    /** 所属病历版本号（前端用于跨版本消息标注） */
    private Integer versionNo;
    /** 消息角色：user / assistant */
    private String role;
    private String content;
    /** 来源：REAL / MOCK */
    private String source;
    private LocalDateTime createdAt;

    /** 兼容既有 7 参数构造签名。 */
    public ChatMessageVO(Long id, Long recordId, Long versionId, String role,
                         String content, String source, LocalDateTime createdAt) {
        this(id, recordId, versionId, null, role, content, source, createdAt);
    }
}
