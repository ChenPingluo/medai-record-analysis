package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.annotation.RequireAdmin;
import com.medai.common.result.Result;
import com.medai.dto.prompt.ModelConfigVO;
import com.medai.dto.prompt.PromptTemplateVO;
import com.medai.dto.prompt.UpdatePromptReq;
import com.medai.service.PromptTemplateService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Prompt 提示词模板管理控制器（仅管理员访问，类级 @RequireAdmin 由拦截器统一校验）。
 */
@RequireAdmin
@RestController
@RequestMapping("/api/prompts")
public class PromptTemplateController {

    private final PromptTemplateService promptTemplateService;

    /**
     * 构造 Prompt 控制器。
     *
     * @param promptTemplateService 模板管理服务
     */
    public PromptTemplateController(PromptTemplateService promptTemplateService) {
        this.promptTemplateService = promptTemplateService;
    }

    /**
     * 查询所有 Prompt 模板列表（含停用模板）。
     *
     * @return 模板列表
     */
    @GetMapping
    public Result<List<PromptTemplateVO>> listAll() {
        return Result.ok(promptTemplateService.listAll());
    }

    /**
     * 查询当前生效的 DeepSeek 模型名称、来源与覆盖优先级说明。
     *
     * @return 模型配置概览
     */
    @GetMapping("/model-config")
    public Result<ModelConfigVO> getEffectiveModelConfig() {
        return Result.ok(promptTemplateService.getEffectiveModelConfig());
    }

    /**
     * 修改 Prompt 模板配置。
     *
     * @param id  模板 ID
     * @param req 修改参数
     * @return 保存后的模板 VO
     */
    @OperationLog(module = "Prompt管理", action = "修改Prompt模板")
    @PutMapping("/{id}")
    public Result<PromptTemplateVO> updatePrompt(@PathVariable Long id,
                                                 @Valid @RequestBody UpdatePromptReq req) {
        PromptTemplateVO vo = promptTemplateService.updatePrompt(id, req);
        return Result.ok("保存成功", vo);
    }

    /**
     * 将指定模板设为默认模板。
     *
     * @param id 模板 ID
     * @return 操作结果
     */
    @OperationLog(module = "Prompt管理", action = "设置默认Prompt模板")
    @PostMapping("/{id}/set-default")
    public Result<Void> setDefault(@PathVariable Long id) {
        promptTemplateService.setDefault(id);
        return Result.ok("已设为默认模板", null);
    }
}
