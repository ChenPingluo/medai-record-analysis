package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.result.Result;
import com.medai.dto.chat.ChatMessageVO;
import com.medai.dto.chat.ChatReplyVO;
import com.medai.dto.chat.SendChatReq;
import com.medai.service.AiChatService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 单病历上下文 AI 问答控制器（成员 C）。
 */
@RestController
@RequestMapping("/api/records/{recordId}/chats")
public class AiChatController {

    private final AiChatService aiChatService;

    /**
     * 构造问答控制器。
     *
     * @param aiChatService 问答服务
     */
    public AiChatController(AiChatService aiChatService) {
        this.aiChatService = aiChatService;
    }

    /**
     * 查询当前用户在该病历下的历史问答列表。
     *
     * @param recordId 病历 ID
     * @return 历史消息列表
     */
    @GetMapping
    public Result<List<ChatMessageVO>> listChats(@PathVariable Long recordId) {
        return Result.ok(aiChatService.listChats(recordId));
    }

    /**
     * 发送病历追问并获取 AI 回答。
     *
     * @param recordId 病历 ID
     * @param req      提问参数
     * @return AI 回复内容与双方消息 ID
     */
    @OperationLog(module = "智能问答", action = "发送病历追问")
    @PostMapping
    public Result<ChatReplyVO> sendChat(@PathVariable Long recordId,
                                        @Valid @RequestBody SendChatReq req) {
        ChatReplyVO vo = aiChatService.sendChat(recordId, req);
        return Result.ok("发送成功", vo);
    }

    /**
     * 清空当前用户在该病历下的对话记录。
     *
     * @param recordId 病历 ID
     * @return 操作结果
     */
    @OperationLog(module = "智能问答", action = "清空病历问答记录")
    @DeleteMapping
    public Result<Void> clearChats(@PathVariable Long recordId) {
        aiChatService.clearChats(recordId);
        return Result.ok("已清空对话记录", null);
    }
}
