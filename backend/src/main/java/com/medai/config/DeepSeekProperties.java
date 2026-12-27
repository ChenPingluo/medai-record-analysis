package com.medai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * DeepSeek 大模型配置属性（前缀 deepseek，由启动类 @ConfigurationPropertiesScan 注册）。
 *
 * <p>apiKey 仅从环境变量 DEEPSEEK_API_KEY 读取，严禁硬编码或返回前端。</p>
 */
@Data
@ConfigurationProperties(prefix = "deepseek")
public class DeepSeekProperties {

    /** DeepSeek API 基础地址 */
    private String baseUrl = "https://api.deepseek.com";
    /** API 密钥（环境变量 DEEPSEEK_API_KEY 注入） */
    private String apiKey;
    /** 默认模型名称 */
    private String model = "deepseek-chat";
    /** 请求超时时间（秒） */
    private int timeoutSeconds = 60;
    /** 是否开启离线 Mock 演示模式（默认 true，可通过 DEEPSEEK_MOCK_ENABLED 覆盖） */
    private boolean mockEnabled = true;
}
