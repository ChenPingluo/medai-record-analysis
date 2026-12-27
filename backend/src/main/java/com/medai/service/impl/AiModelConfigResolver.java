package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.config.DeepSeekProperties;
import com.medai.entity.PromptTemplate;
import com.medai.mapper.PromptTemplateMapper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;

/**
 * 统一的 DeepSeek 模型与模板解析器（智能分析、多轮问答、发送预览与模板管理共用同一优先级规则）。
 *
 * <p>模型覆盖优先级（唯一真相）：
 * 1. 当前生效的启用 Prompt 模板配置的 model_name（来源：TEMPLATE）；
 * 2. 环境变量 DEEPSEEK_MODEL / application.yml 的 deepseek.model（来源：ENV）；
 * 3. 内置默认 deepseek-chat（来源：DEFAULT）。</p>
 */
@Component
public class AiModelConfigResolver {

    /** 统一说明文案，供管理端与分析页展示 */
    public static final String PRECEDENCE_RULE =
            "覆盖顺序：启用 Prompt 模板 model_name（TEMPLATE） > 环境变量 DEEPSEEK_MODEL（ENV） > 内置默认 deepseek-chat（DEFAULT）";

    private static final String BUILTIN_DEFAULT_MODEL = "deepseek-chat";

    private final PromptTemplateMapper promptTemplateMapper;
    private final DeepSeekProperties deepSeekProperties;

    /**
     * 构造统一模型配置解析器。
     */
    public AiModelConfigResolver(PromptTemplateMapper promptTemplateMapper,
                                 DeepSeekProperties deepSeekProperties) {
        this.promptTemplateMapper = promptTemplateMapper;
        this.deepSeekProperties = deepSeekProperties;
    }

    /**
     * 解析当前生效的 Prompt 模板（指定模板需存在且启用；否则按默认启用 → 任意启用 → 内存兜底）。
     *
     * @param templateId 指定模板 ID（可为 null）
     * @return 生效的模板实体（内存兜底时 id 为 null，modelName 留空以走 ENV/DEFAULT）
     */
    public PromptTemplate resolveActiveTemplate(Long templateId) {
        if (templateId != null) {
            PromptTemplate template = promptTemplateMapper.selectById(templateId);
            if (template == null || (template.getStatus() != null && template.getStatus() == 0)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "所选 Prompt 模板不存在或已停用");
            }
            return template;
        }
        PromptTemplate template = promptTemplateMapper.selectOne(new LambdaQueryWrapper<PromptTemplate>()
                .eq(PromptTemplate::getIsDefault, 1)
                .eq(PromptTemplate::getStatus, 1)
                .orderByAsc(PromptTemplate::getId)
                .last("LIMIT 1"));
        if (template == null) {
            template = promptTemplateMapper.selectOne(new LambdaQueryWrapper<PromptTemplate>()
                    .eq(PromptTemplate::getStatus, 1)
                    .orderByAsc(PromptTemplate::getId)
                    .last("LIMIT 1"));
        }
        if (template != null) {
            return template;
        }
        PromptTemplate fallback = new PromptTemplate();
        fallback.setName("内置兜底分析模板");
        fallback.setSystemPrompt(DeepSeekClientServiceImpl.DEFAULT_SYSTEM_PROMPT);
        fallback.setModelName(null);
        fallback.setTemperature(new BigDecimal("0.2"));
        fallback.setStatus(1);
        return fallback;
    }

    /**
     * 根据给定模板与环境变量配置计算最终生效的模型及来源。
     *
     * @param template 生效模板（可为 null）
     * @return 生效模型信息
     */
    public EffectiveModel resolveEffectiveModel(PromptTemplate template) {
        return resolveStatic(template, deepSeekProperties);
    }

    /**
     * 解析当前默认生效模型（供问答与管理页复用）。
     */
    public EffectiveModel resolveDefaultEffectiveModel() {
        return resolveStatic(resolveActiveTemplate(null), deepSeekProperties);
    }

    /**
     * 无状态静态解析方法，便于客户端与单元测试直接调用。
     *
     * @param template   当前模板（可为 null）
     * @param properties DeepSeek 环境配置
     * @return 生效模型名称、来源编码与中文说明
     */
    public static EffectiveModel resolveStatic(PromptTemplate template, DeepSeekProperties properties) {
        String envModel = properties != null && StringUtils.hasText(properties.getModel())
                ? properties.getModel().trim() : null;
        if (template != null && StringUtils.hasText(template.getModelName())) {
            String name = limit(template.getModelName().trim(), 50);
            return new EffectiveModel(name, "TEMPLATE", "Prompt 模板", template.getId(), template.getName(), envModel);
        }
        if (envModel != null) {
            String name = limit(envModel, 50);
            return new EffectiveModel(name, "ENV", "环境变量 DEEPSEEK_MODEL",
                    template != null ? template.getId() : null,
                    template != null ? template.getName() : null,
                    envModel);
        }
        return new EffectiveModel(BUILTIN_DEFAULT_MODEL, "DEFAULT", "内置默认",
                template != null ? template.getId() : null,
                template != null ? template.getName() : null,
                null);
    }

    private static String limit(String text, int maxLen) {
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    /** 生效模型结果载体。 */
    public record EffectiveModel(String modelName,
                                 String source,
                                 String sourceLabel,
                                 Long templateId,
                                 String templateName,
                                 String envModel) {
    }
}
