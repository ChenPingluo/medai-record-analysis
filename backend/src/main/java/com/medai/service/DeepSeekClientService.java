package com.medai.service;

import com.medai.dto.analysis.AiAnalysisPayload;
import com.medai.entity.MedicalRecord;
import com.medai.entity.MedicalRecordVersion;
import com.medai.entity.PatientInfo;
import com.medai.entity.PromptTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * DeepSeek 大模型调用客户端接口（成员 C）。
 *
 * <p>封装 OpenAI 兼容的 POST /chat/completions 调用、JSON 清洗解析与离线动态 Mock 降级。</p>
 */
public interface DeepSeekClientService {

    /**
     * 执行结构化病历智能分析（真实模式返回 REAL，Mock 模式返回基于当前病历原文动态生成的 MOCK 数据）。
     *
     * @param patient  患者基础档案
     * @param record   病历主表信息
     * @param version  病历版本（含原文 rawContent）
     * @param template Prompt 模板（提供 systemPrompt、modelName、temperature）
     * @return DeepSeek 结构化分析结果（含原始响应文本、来源与耗时）
     */
    DeepSeekResult analyze(PatientInfo patient, MedicalRecord record, MedicalRecordVersion version, PromptTemplate template);

    /**
     * 通用多轮对话调用（不强制 JSON 输出格式，适用于病历上下文 AI 问答）。
     *
     * @param messages    OpenAI 格式消息列表（role: system / user / assistant）
     * @param modelName   模型名称（为空时使用默认 deepseek-chat）
     * @param temperature 采样温度
     * @return 对话回复文本、来源（REAL / MOCK）与模型名
     */
    ChatResult chat(List<Map<String, String>> messages, String modelName, BigDecimal temperature);

    /**
     * 便捷方法：仅获取对话回复文本。
     *
     * @param messages    消息列表
     * @param modelName   模型名称
     * @param temperature 采样温度
     * @return AI 回复文本
     */
    default String chatCompletion(List<Map<String, String>> messages, String modelName, BigDecimal temperature) {
        ChatResult result = chat(messages, modelName, temperature);
        return result == null ? null : result.content();
    }

    /**
     * 病历智能分析结果值对象。
     *
     * @param payload     反序列化后的结构化载荷
     * @param rawResponse 模型原始返回文本（用于落库排错）
     * @param source      来源标识：REAL / MOCK
     * @param modelName   模型名称
     * @param durationMs  耗时毫秒数
     */
    record DeepSeekResult(AiAnalysisPayload payload, String rawResponse, String source, String modelName, int durationMs) {
    }

    /**
     * 通用对话结果值对象。
     *
     * @param content   回复文本
     * @param source    来源标识：REAL / MOCK
     * @param modelName 模型名称
     */
    record ChatResult(String content, String source, String modelName) {
    }
}
