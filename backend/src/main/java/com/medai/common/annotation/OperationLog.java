package com.medai.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作日志注解：标注在 Controller 方法上，由 OperationLogAspect 自动采集操作与异常日志落库。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OperationLog {

    /** 所属功能模块名称（如“患者管理”） */
    String module();

    /** 具体操作描述（如“新建患者档案”） */
    String action();
}
