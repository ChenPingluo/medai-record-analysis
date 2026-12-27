package com.medai.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medai.common.annotation.RequireAdmin;
import com.medai.common.context.LoginUser;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.Result;
import com.medai.common.util.JwtUtil;
import com.medai.entity.SysUser;
import com.medai.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * JWT 登录认证与角色权限拦截器。
 *
 * <p>职责：
 * 1. OPTIONS 预检请求直接放行；
 * 2. 解析 Authorization: Bearer &lt;token&gt;，失败直接写出 HTTP 200 + Result.fail(401, "登录已过期或未登录")；
 * 3. 实时核对数据库 sys_user 启用状态与角色，确保停用账号或角色变更即时生效；
 * 4. 成功后将最新 LoginUser 写入 UserContext，并校验方法/类上的 @RequireAdmin（非 ADMIN 抛 403 业务异常）；
 * 5. afterCompletion 中无条件清理 UserContext。</p>
 */
@Slf4j
@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;
    private final SysUserMapper sysUserMapper;

    /**
     * 构造拦截器。ObjectMapper 与 SysUserMapper 使用 @Lazy 延迟注入，避免与 WebMvcConfig/MyBatis 初始化形成循环依赖。
     *
     * @param jwtUtil       JWT 工具类
     * @param objectMapper  JSON 序列化器
     * @param sysUserMapper 系统用户 Mapper（仅读取状态与角色字段，即时生效停用限制）
     */
    public JwtAuthInterceptor(JwtUtil jwtUtil, @Lazy ObjectMapper objectMapper, @Lazy SysUserMapper sysUserMapper) {
        this.jwtUtil = jwtUtil;
        this.objectMapper = objectMapper;
        this.sysUserMapper = sysUserMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        String token = extractToken(request);
        request.setAttribute("__REQ_START_MS__", System.currentTimeMillis());
        LoginUser loginUser = null;
        if (StringUtils.hasText(token)) {
            try {
                loginUser = jwtUtil.parseLoginUser(token);
            } catch (Exception e) {
                log.debug("JWT 解析失败或已过期: {}", e.getMessage());
            }
        }

        if (loginUser == null || loginUser.getUserId() == null) {
            writeUnauthorized(response, "登录已过期或未登录");
            return false;
        }

        // 实时核查账号存在性与启用状态（不加载 password_hash），避免停用后旧令牌仍可继续调用接口
        SysUser dbUser = sysUserMapper.selectOne(Wrappers.lambdaQuery(SysUser.class)
                .select(SysUser::getId, SysUser::getUsername, SysUser::getRealName,
                        SysUser::getDepartment, SysUser::getRole, SysUser::getStatus)
                .eq(SysUser::getId, loginUser.getUserId()));
        if (dbUser == null || (dbUser.getStatus() != null && dbUser.getStatus() == 0)) {
            writeUnauthorized(response, "账号已被禁用或不存在，请重新登录");
            return false;
        }
        loginUser.setUsername(dbUser.getUsername());
        loginUser.setRealName(dbUser.getRealName());
        loginUser.setDepartment(dbUser.getDepartment());
        loginUser.setRole(dbUser.getRole());

        request.setAttribute("__LOGIN_USER__", loginUser);

        try {
            // 校验方法级或类级 @RequireAdmin 注解
            RequireAdmin methodAnn = AnnotationUtils.findAnnotation(handlerMethod.getMethod(), RequireAdmin.class);
            RequireAdmin classAnn = methodAnn != null
                    ? null : AnnotationUtils.findAnnotation(handlerMethod.getBeanType(), RequireAdmin.class);
            if ((methodAnn != null || classAnn != null) && !"ADMIN".equals(loginUser.getRole())) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "需要管理员权限");
            }
            UserContext.set(loginUser);
            return true;
        } catch (RuntimeException e) {
            // preHandle 抛出异常时 Spring 不会回调 afterCompletion，必须在此手动清理 ThreadLocal
            UserContext.clear();
            throw e;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }

    /** 从 Authorization 请求头提取纯 Token 字符串。 */
    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        return null;
    }

    /** 写出统一 401 业务码 JSON（HTTP 状态码为 200）。 */
    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE + ";charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(
                Result.fail(ErrorCode.UNAUTHORIZED, message)));
        response.getWriter().flush();
    }
}
