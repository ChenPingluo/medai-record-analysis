package com.medai.config;

import com.medai.service.QcEvaluateService;
import com.medai.service.impl.NoopQcEvaluateServiceImpl;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 质控评估兜底 Bean 配置。
 *
 * <p>仅当容器内不存在任何 QcEvaluateService 实现 Bean 时才注册空实现；
 * 成员 D 编写 @Service（及 @Primary）的 QcEvaluateServiceImpl 后自动失效，绝不产生 Bean 冲突。</p>
 */
@Configuration
public class QcFallbackConfig {

    /**
     * 注册质控兜底空实现。
     *
     * @return QcEvaluateService 空实现实例
     */
    @Bean
    @ConditionalOnMissingBean(QcEvaluateService.class)
    public QcEvaluateService qcEvaluateService() {
        return new NoopQcEvaluateServiceImpl();
    }
}
