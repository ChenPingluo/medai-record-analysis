package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 单病历 AI 问答消息实体（对应表 ai_chat_message，成员 C 使用）。
 */
@Data
@TableName("ai_chat_message")
public class AiChatMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 消息主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 关联病历 ID */
    private Long recordId;
    /** 对话基于的病历版本 ID */
    private Long versionId;
    /** 提问用户 ID */
    private Long userId;
    /** 消息角色：user / assistant */
    private String role;
    /** 对话内容 */
    private String content;
    /** 回复来源：REAL / MOCK */
    private String source;
    /** 发送时间 */
    private LocalDateTime createdAt;
}
