package com.medai.service;

import com.medai.dto.prompt.ModelConfigVO;
import com.medai.dto.prompt.PromptTemplateVO;
import com.medai.dto.prompt.UpdatePromptReq;

import java.util.List;

/**
 * Prompt 提示词模板管理服务接口（成员 C，仅管理员可用）。
 */
public interface PromptTemplateService {

    /**
     * 查询全部 Prompt 模板（含停用，默认模板置顶，按 id 升序）。
     *
     * @return 模板 VO 列表
     */
    List<PromptTemplateVO> listAll();

    /**
     * 获取当前全局生效的模型名称、配置来源及覆盖优先级说明。
     *
     * @return 模型配置概览 VO
     */
    ModelConfigVO getEffectiveModelConfig();

    /**
     * 修改模板内容、模型、温度与启用状态。
     *
     * @param id  模板 ID
     * @param req 更新请求
     * @return 更新后的模板 VO
     */
    PromptTemplateVO updatePrompt(Long id, UpdatePromptReq req);

    /**
     * 将指定启用模板设为默认模板（事务内将其余模板取消默认）。
     *
     * @param id 模板 ID
     */
    void setDefault(Long id);
}
