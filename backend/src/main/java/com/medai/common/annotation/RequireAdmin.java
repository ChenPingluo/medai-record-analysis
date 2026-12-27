package com.medai.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 管理员权限注解：标注在 Controller 类或方法上，要求当前登录角色必须为 ADMIN。
 *
 * <p>非 ADMIN 访问时由 JwtAuthInterceptor 抛出 403 业务异常。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireAdmin {
}
