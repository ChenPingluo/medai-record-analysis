package com.medai.common.aspect;

import com.medai.common.annotation.OperationLog;
import com.medai.common.context.UserContext;
import com.medai.common.result.Result;
import com.medai.common.util.LogErrorSanitizer;
import com.medai.entity.SysOperationLog;
import com.medai.mapper.SysOperationLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.MDC;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.time.LocalDateTime;

/**
 * 操作与异常日志 AOP 切面。
 *
 * <p>环绕拦截所有标注 @OperationLog 的方法，记录模块、动作、URI、IP、耗时、状态与异常摘要并落库。
 * 日志写库本身包裹在 try-catch 中，绝不因日志表异常影响主业务；业务异常原样重抛。</p>
 */
@Slf4j
@Aspect
@Component
public class OperationLogAspect {

    /** 请求属性：标记业务层已在同事务内写入自定义成功审计摘要，切面跳过通用成功日志 */
    public static final String SKIP_SUCCESS_LOG_ATTR = "__OP_LOG_SKIP_SUCCESS__";
    private static final int MAX_ERROR_MSG_LEN = 1000;
    private static final int MAX_URI_LEN = 255;

    private final SysOperationLogMapper sysOperationLogMapper;

    /**
     * 构造切面。
     *
     * @param sysOperationLogMapper 操作日志 Mapper
     */
    public OperationLogAspect(SysOperationLogMapper sysOperationLogMapper) {
        this.sysOperationLogMapper = sysOperationLogMapper;
    }

    /**
     * 环绕通知：统计耗时、捕获异常状态并在 finally 中持久化日志。
     *
     * @param joinPoint 切点连接点
     * @return 原业务方法返回值
     * @throws Throwable 原业务方法抛出的异常原样向上重抛
     */
    @Around("@annotation(com.medai.common.annotation.OperationLog)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        long startTime = System.currentTimeMillis();
        OperationLog annotation = resolveAnnotation(joinPoint);
        String module = annotation != null ? annotation.module() : "未命名模块";
        String action = annotation != null ? annotation.action() : joinPoint.getSignature().getName();

        HttpServletRequest request = currentRequest();
        String httpMethod = request != null ? request.getMethod() : "-";
        String requestUri = request != null ? request.getRequestURI() : "-";
        String requestIp = resolveClientIp(request);

        String status = "SUCCESS";
        String errorMsg = null;
        Object returnValue = null;
        try {
            Object result = joinPoint.proceed();
            returnValue = result;
            // 若接口未抛异常但直接返回 Result.fail(...)，同样视为失败记录，按业务码安全摘要落库
            if (result instanceof Result<?> r && r.getCode() != 200) {
                status = "FAIL";
                errorMsg = LogErrorSanitizer.summarizeBusinessResult(r.getCode(), r.getMessage(), MDC.get("requestId"));
            }
            return result;
        } catch (Throwable e) {
            status = "FAIL";
            errorMsg = LogErrorSanitizer.summarizeThrowable(e, MDC.get("requestId"));
            throw e;
        } finally {
            long costMs = System.currentTimeMillis() - startTime;
            saveLogSafely(module, action, httpMethod, requestUri, requestIp,
                    status, costMs, errorMsg, joinPoint.getArgs(), returnValue);
        }
    }

    /** 标记当前请求已在业务事务内写入成功审计摘要，切面将在 SUCCESS 时跳过通用成功日志。 */
    public static void markSuccessLogRecorded() {
        try {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                attrs.getRequest().setAttribute(SKIP_SUCCESS_LOG_ATTR, Boolean.TRUE);
            }
        } catch (Exception ignored) {
            // 非 Web 线程调用时忽略
        }
    }

    /** 安全落库日志，任何异常仅记录 warn 不影响主流程。 */
    private void saveLogSafely(String module, String action, String httpMethod, String requestUri,
                               String requestIp, String status, long costMs, String errorMsg,
                               Object[] args, Object returnValue) {
        HttpServletRequest current = currentRequest();
        // 标记本次请求已被 AOP 审计覆盖，防止全局异常处理器对同一异常重复记录 403 日志
        if (current != null) {
            current.setAttribute("__OP_LOG_RECORDED__", Boolean.TRUE);
            // 业务层同事务已写入成功摘要时跳过通用成功日志；失败回滚时仍由切面补记 FAIL 日志
            if ("SUCCESS".equals(status) && Boolean.TRUE.equals(current.getAttribute(SKIP_SUCCESS_LOG_ATTR))) {
                return;
            }
        }
        try {
            SysOperationLog entity = new SysOperationLog();
            String requestId = MDC.get("requestId");
            Long userId = UserContext.getUserId();
            // 登录接口无 UserContext，正常返回时尝试从 Result.data(LoginVO).user.id 提取 userId
            if (userId == null && "SUCCESS".equals(status)) {
                userId = resolveUserIdFromResult(returnValue);
            }
            entity.setRequestId(StringUtils.hasText(requestId) ? requestId : "-");
            entity.setUserId(userId);
            entity.setUsername(resolveUsername(args));
            entity.setModule(truncate(module, 50));
            entity.setAction(truncate(action, 100));
            entity.setHttpMethod(truncate(httpMethod, 10));
            entity.setRequestUri(truncate(requestUri, MAX_URI_LEN));
            entity.setRequestIp(truncate(requestIp, 64));
            entity.setStatus(status);
            entity.setCostMs((int) Math.min(Integer.MAX_VALUE, Math.max(0, costMs)));
            entity.setErrorMsg(errorMsg != null ? truncate(errorMsg, MAX_ERROR_MSG_LEN) : null);
            entity.setCreatedAt(LocalDateTime.now());
            sysOperationLogMapper.insert(entity);
        } catch (Exception e) {
            log.warn("写入操作日志失败（不影响主业务执行）: {}", e.getMessage());
        }
    }

    /** 获取注解信息（兼容 CGLIB 代理桥接方法）。 */
    private OperationLog resolveAnnotation(ProceedingJoinPoint joinPoint) {
        if (joinPoint.getSignature() instanceof MethodSignature signature) {
            Method method = signature.getMethod();
            OperationLog ann = AnnotationUtils.findAnnotation(method, OperationLog.class);
            if (ann != null) {
                return ann;
            }
            Method targetMethod = null;
            try {
                targetMethod = joinPoint.getTarget().getClass().getMethod(method.getName(), method.getParameterTypes());
                return AnnotationUtils.findAnnotation(targetMethod, OperationLog.class);
            } catch (NoSuchMethodException ignored) {
                return null;
            }
        }
        return null;
    }

    /** 获取当前登录账号；登录接口尚未建立会话时，尝试从方法参数对象的 username 属性提取。 */
    private String resolveUsername(Object[] args) {
        String username = UserContext.getUsername();
        if (StringUtils.hasText(username) || args == null) {
            return username;
        }
        for (Object arg : args) {
            if (arg == null || arg instanceof HttpServletRequest) {
                continue;
            }
            try {
                Object value = arg.getClass().getMethod("getUsername").invoke(arg);
                if (value instanceof String s && StringUtils.hasText(s)) {
                    return s;
                }
            } catch (Exception ignored) {
                // 非登录参数对象直接忽略
            }
        }
        return null;
    }

    /** 从正常返回的 Result 载荷中反射提取 getUser().getId()（如登录返回 LoginVO），失败安全返回 null。 */
    private Long resolveUserIdFromResult(Object returnValue) {
        try {
            if (!(returnValue instanceof Result<?> result)
                    || result.getCode() != 200 || result.getData() == null) {
                return null;
            }
            Object userObj = result.getData().getClass().getMethod("getUser").invoke(result.getData());
            if (userObj == null) {
                return null;
            }
            Object idObj = userObj.getClass().getMethod("getId").invoke(userObj);
            return idObj instanceof Number number ? number.longValue() : null;
        } catch (Exception ignored) {
            // 非 LoginVO 返回值（无 getUser/getId 方法）直接忽略
            return null;
        }
    }

    /** 获取当前请求对象（非 Web 线程调用时返回 null）。 */
    private HttpServletRequest currentRequest() {
        try {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
                return attrs.getRequest();
            }
        } catch (Exception ignored) {
            // 忽略非 Servlet 环境异常
        }
        return null;
    }

    /** 提取真实客户端 IP（优先代理转发头）。 */
    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "-";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded) && !"unknown".equalsIgnoreCase(forwarded)) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp) && !"unknown".equalsIgnoreCase(realIp)) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    /** 字符串按最大长度截断。 */
    private String truncate(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }
}
