package com.medai.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * SpringDoc OpenAPI 接口文档配置（含 JWT Bearer 鉴权按钮支持）。
 */
@Configuration
public class OpenApiConfig {

    /** 安全方案名称 */
    private static final String SECURITY_SCHEME_NAME = "BearerAuth";

    /**
     * 构建 OpenAPI 文档元信息与全局 Bearer JWT 鉴权定义。
     */
    @Bean
    public OpenAPI medAiOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("智能病历分析与质控系统 API")
                        .description("基于 Spring Boot 3 + DeepSeek 的病历结构化提取、原文溯源、质控复核与统计接口文档")
                        .version("1.0.0"))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME_NAME,
                        new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("请输入登录接口返回的 JWT Token（无需手动加 Bearer 前缀）")));
    }
}
