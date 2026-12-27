package com.medai;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 智能病历分析与质控系统后端启动入口。
 *
 * <p>统一开启 MyBatis Mapper 扫描与 {@code @ConfigurationProperties} 配置属性扫描。</p>
 */
@SpringBootApplication
@MapperScan("com.medai.mapper")
@ConfigurationPropertiesScan
public class MedAiApplication {

    /**
     * 应用主入口方法。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(MedAiApplication.class, args);
    }
}
