package com.medai.controller;

import com.medai.common.result.Result;
import com.medai.config.DeepSeekProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 系统健康检查接口（无需登录即可访问）。
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final DeepSeekProperties deepSeekProperties;

    /**
     * 构造健康检查控制器。
     *
     * @param deepSeekProperties DeepSeek 配置属性
     */
    public HealthController(DeepSeekProperties deepSeekProperties) {
        this.deepSeekProperties = deepSeekProperties;
    }

    /**
     * 基础健康探活接口。
     *
     * @return Result.ok("UP")
     */
    @GetMapping
    public Result<String> health() {
        return Result.ok("UP");
    }

    /**
     * 运行模式查询接口：供前端顶栏展示 DeepSeek 实时 / Mock 演示徽标。
     *
     * @return 包含 status 与 mockEnabled 的 Map
     */
    @GetMapping("/mode")
    public Result<Map<String, Object>> mode() {
        return Result.ok(Map.of("status", "UP", "mockEnabled", deepSeekProperties.isMockEnabled()));
    }
}
