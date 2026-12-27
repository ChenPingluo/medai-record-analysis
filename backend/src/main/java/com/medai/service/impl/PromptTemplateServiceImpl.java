package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.config.DeepSeekProperties;
import com.medai.dto.prompt.ModelConfigVO;
import com.medai.dto.prompt.PromptTemplateVO;
import com.medai.dto.prompt.UpdatePromptReq;
import com.medai.entity.PromptTemplate;
import com.medai.mapper.PromptTemplateMapper;
import com.medai.service.PromptTemplateService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Prompt 模板管理服务实现（写操作均在事务内完成）。
 */
@Service
public class PromptTemplateServiceImpl implements PromptTemplateService {

    private final PromptTemplateMapper promptTemplateMapper;
    private final AiModelConfigResolver modelConfigResolver;
    private final DeepSeekProperties deepSeekProperties;

    /**
     * 构造模板服务实现。
     *
     * @param promptTemplateMapper 模板 Mapper
     * @param modelConfigResolver  统一模型配置解析器
     * @param deepSeekProperties   DeepSeek 环境配置
     */
    public PromptTemplateServiceImpl(PromptTemplateMapper promptTemplateMapper,
                                     AiModelConfigResolver modelConfigResolver,
                                     DeepSeekProperties deepSeekProperties) {
        this.promptTemplateMapper = promptTemplateMapper;
        this.modelConfigResolver = modelConfigResolver;
        this.deepSeekProperties = deepSeekProperties;
    }

    @Override
    public ModelConfigVO getEffectiveModelConfig() {
        AiModelConfigResolver.EffectiveModel effective = modelConfigResolver.resolveDefaultEffectiveModel();
        return new ModelConfigVO(
                deepSeekProperties.isMockEnabled(),
                effective.modelName(),
                effective.source(),
                effective.sourceLabel(),
                effective.templateId(),
                effective.templateName(),
                effective.envModel(),
                AiModelConfigResolver.PRECEDENCE_RULE
        );
    }

    @Override
    public List<PromptTemplateVO> listAll() {
        List<PromptTemplate> list = promptTemplateMapper.selectList(new LambdaQueryWrapper<PromptTemplate>()
                .orderByDesc(PromptTemplate::getIsDefault)
                .orderByAsc(PromptTemplate::getId));
        List<PromptTemplateVO> voList = new ArrayList<>();
        if (list != null) {
            for (PromptTemplate t : list) {
                voList.add(toVO(t));
            }
        }
        return voList;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PromptTemplateVO updatePrompt(Long id, UpdatePromptReq req) {
        PromptTemplate template = id != null ? promptTemplateMapper.selectById(id) : null;
        if (template == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "Prompt 模板不存在");
        }
        if (req == null || !StringUtils.hasText(req.getName()) || !StringUtils.hasText(req.getSystemPrompt())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "模板名称与提示词内容不能为空");
        }
        template.setName(req.getName().trim());
        template.setSystemPrompt(req.getSystemPrompt());
        if (StringUtils.hasText(req.getModelName())) {
            template.setModelName(req.getModelName().trim());
        } else if (!StringUtils.hasText(template.getModelName())) {
            template.setModelName("deepseek-chat");
        }
        if (req.getTemperature() != null) {
            BigDecimal temp = req.getTemperature();
            if (temp.compareTo(BigDecimal.ZERO) < 0) {
                temp = BigDecimal.ZERO;
            }
            if (temp.compareTo(BigDecimal.ONE) > 0) {
                temp = BigDecimal.ONE;
            }
            template.setTemperature(temp);
        }
        if (req.getStatus() != null) {
            template.setStatus(req.getStatus());
        }
        template.setUpdatedBy(UserContext.getUserId());
        template.setUpdatedAt(LocalDateTime.now());
        promptTemplateMapper.updateById(template);
        return toVO(template);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setDefault(Long id) {
        PromptTemplate template = id != null ? promptTemplateMapper.selectById(id) : null;
        if (template == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "Prompt 模板不存在");
        }
        if (template.getStatus() != null && template.getStatus() == 0) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "该模板已停用，无法设为默认");
        }
        LocalDateTime now = LocalDateTime.now();
        Long operatorId = UserContext.getUserId();
        // 先清除所有模板默认标记，再单独标记目标模板，保证唯一默认
        promptTemplateMapper.update(null, new UpdateWrapper<PromptTemplate>()
                .set("is_default", 0)
                .set("updated_at", now));
        promptTemplateMapper.update(null, new UpdateWrapper<PromptTemplate>()
                .eq("id", id)
                .set("is_default", 1)
                .set("updated_by", operatorId)
                .set("updated_at", now));
    }

    private PromptTemplateVO toVO(PromptTemplate t) {
        PromptTemplateVO vo = new PromptTemplateVO();
        vo.setId(t.getId());
        vo.setTemplateCode(t.getTemplateCode());
        vo.setName(t.getName());
        vo.setSystemPrompt(t.getSystemPrompt());
        vo.setModelName(t.getModelName());
        vo.setTemperature(t.getTemperature());
        vo.setIsDefault(t.getIsDefault());
        vo.setStatus(t.getStatus());
        vo.setUpdatedBy(t.getUpdatedBy());
        vo.setCreatedAt(t.getCreatedAt());
        vo.setUpdatedAt(t.getUpdatedAt());
        return vo;
    }
}
