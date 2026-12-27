package com.medai.service;

import com.medai.dto.chat.ChatMessageVO;
import com.medai.dto.chat.ChatReplyVO;
import com.medai.dto.chat.SendChatReq;

import java.util.List;

/**
 * 单病历上下文 AI 多轮问答服务接口（成员 C）。
 */
public interface AiChatService {

    /**
     * 查询当前用户在某病历下的历史问答列表（按时间升序）。
     *
     * @param recordId 病历 ID
     * @return 当前用户的历史消息列表
     */
    List<ChatMessageVO> listChats(Long recordId);

    /**
     * 发送一次追问并保存用户与 AI 助手两条消息。
     *
     * @param recordId 病历 ID
     * @param req      提问参数（可选 versionId + question）
     * @return 回复内容与双方消息 ID
     */
    ChatReplyVO sendChat(Long recordId, SendChatReq req);

    /**
     * 清空当前用户在该病历下的全部对话记录。
     *
     * @param recordId 病历 ID
     */
    void clearChats(Long recordId);
}
