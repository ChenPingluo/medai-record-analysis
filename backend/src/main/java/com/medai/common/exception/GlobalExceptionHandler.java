package com.medai.common.exception;

import com.medai.common.context.LoginUser;
import com.medai.common.context.UserContext;
import com.medai.common.result.ErrorCode;
import com.medai.common.result.Result;
import com.medai.common.util.LogErrorSanitizer;
import com.medai.entity.SysOperationLog;
import com.medai.mapper.SysOperationLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDateTime;

/**
 * 全局异常处理器。
 *
 * <p>统一约定：HTTP 状态码始终返回 200，业务结果通过响应体 {@link Result} 的 code 字段表达，
 * 便于前端 Axios 响应拦截器与自动化测试统一按 body.code 处理。</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private final ObjectProvider<SysOperationLogMapper> logMapperProvider;

    /**
     * 构造全局异常处理器。
     *
     * @param logMapperProvider 操作日志 Mapper 延迟提供者（避免 MVC 初始化早期循环依赖）
     */
    public GlobalExceptionHandler(ObjectProvider<SysOperationLogMapper> logMapperProvider) {
        this.logMapperProvider = logMapperProvider;
    }

    /**
     * 处理业务异常（直接透传业务码、提示与可选结构化冲突数据）；对未被 AOP 覆盖的 403 越权拦截补写审计日志。
     */
    @ExceptionHandler(BusinessException.class)
    public Result<Object> handleBusinessException(BusinessException e) {
        log.warn("业务异常 [code={}]: {} (requestId={})", e.getCode(), e.getMessage(), MDC.get("requestId"));
        if (e.getCode() == ErrorCode.FORBIDDEN) {
            recordForbiddenAudit(e.getMessage());
        }
        return e.getData() != null
                ? Result.fail(e.getCode(), e.getMessage(), e.getData())
                : Result.fail(e.getCode(), e.getMessage());
    }

    /** 将未经过 @OperationLog 切面的 403 越权访问记录到 sys_operation_log，满足安全审计闭环。 */
    private void recordForbiddenAudit(String reason) {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) {
                return;
            }
            HttpServletRequest request = attrs.getRequest();
            if (Boolean.TRUE.equals(request.getAttribute("__OP_LOG_RECORDED__"))) {
                return;
            }
            SysOperationLog entity = new SysOperationLog();
            String requestId = MDC.get("requestId");
            entity.setRequestId(StringUtils.hasText(requestId) ? requestId : "-");
            String username = UserContext.getUsername();
            Long userId = UserContext.getUserId();
            Object lu = request.getAttribute("__LOGIN_USER__");
            if (lu instanceof LoginUser loginUser) {
                if (username == null) {
                    username = loginUser.getUsername();
                }
                if (userId == null) {
                    userId = loginUser.getUserId();
                }
            }
            entity.setUserId(userId);
            entity.setUsername(username != null ? username : "anonymous");
            entity.setModule("权限与越权拦截");
            entity.setAction(truncate("越权访问拦截 " + request.getMethod(), 100));
            entity.setHttpMethod(truncate(request.getMethod(), 10));
            entity.setRequestUri(truncate(request.getRequestURI(), 255));
            String ip = request.getHeader("X-Forwarded-For");
            if (!StringUtils.hasText(ip)) {
                ip = request.getRemoteAddr();
            } else {
                ip = ip.split(",")[0].trim();
            }
            entity.setRequestIp(truncate(ip, 64));
            entity.setStatus("FAIL");
            Object startAttr = request.getAttribute("__REQ_START_MS__");
            long costMs = startAttr instanceof Long start ? Math.max(0, System.currentTimeMillis() - start) : 0L;
            entity.setCostMs((int) Math.min(Integer.MAX_VALUE, costMs));
            String safeReason = LogErrorSanitizer.summarizeBusinessResult(
                    ErrorCode.FORBIDDEN, reason != null ? reason : "无权访问该数据", entity.getRequestId());
            entity.setErrorMsg(truncate(safeReason, 1000));
            entity.setCreatedAt(LocalDateTime.now());
            SysOperationLogMapper mapper = logMapperProvider.getIfAvailable();
            if (mapper != null) {
                mapper.insert(entity);
            }
        } catch (Exception ex) {
            log.warn("写入越权审计日志失败: {}", ex.getMessage());
        }
    }

    private String truncate(String text, int max) {
        return text != null && text.length() > max ? text.substring(0, max) : text;
    }

    /**
     * 处理 @RequestBody + @Valid 参数校验失败异常。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        String msg = firstFieldErrorMessage(e);
        log.warn("请求参数校验失败: {} (requestId={})", msg, MDC.get("requestId"));
        return Result.fail(ErrorCode.BAD_REQUEST, msg);
    }

    /**
     * 处理表单绑定 @Valid 校验失败异常。
     */
    @ExceptionHandler(BindException.class)
    public Result<Void> handleBindException(BindException e) {
        String msg = firstFieldErrorMessage(e);
        log.warn("表单参数绑定校验失败: {} (requestId={})", msg, MDC.get("requestId"));
        return Result.fail(ErrorCode.BAD_REQUEST, msg);
    }

    /**
     * 处理方法参数级 @Validated 约束违反异常（如 @RequestParam @Min）。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public Result<Void> handleConstraintViolation(ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream()
                .findFirst()
                .map(ConstraintViolation::getMessage)
                .orElse("参数校验失败");
        log.warn("方法参数约束校验失败: {} (requestId={})", msg, MDC.get("requestId"));
        return Result.fail(ErrorCode.BAD_REQUEST, msg);
    }

    /**
     * 处理请求体缺失或 JSON 格式错误异常。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleHttpMessageNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体不可读: {} (requestId={})", e.getMessage(), MDC.get("requestId"));
        return Result.fail(ErrorCode.BAD_REQUEST, "请求参数格式错误: 请求体缺失或 JSON 格式非法");
    }

    /**
     * 处理缺少必需请求参数异常。
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Void> handleMissingParameter(MissingServletRequestParameterException e) {
        return Result.fail(ErrorCode.BAD_REQUEST, "请求参数格式错误: 缺少必需参数 " + e.getParameterName());
    }

    /**
     * 处理请求参数类型转换失败异常（如 Long 参数传入非数字）。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return Result.fail(ErrorCode.BAD_REQUEST, "请求参数格式错误: 参数 " + e.getName() + " 类型不匹配");
    }

    /**
     * 处理文件上传超过大小限制异常。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e) {
        log.warn("上传文件超出大小限制: {}", e.getMessage());
        return Result.fail(ErrorCode.BAD_REQUEST, "文件大小超过 10MB 限制");
    }

    /**
     * 兜底处理所有未预期系统异常，避免堆栈信息直接暴露给前端。
     */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleException(Exception e) {
        log.error("未预期系统异常 (requestId={})", MDC.get("requestId"), e);
        return Result.fail(ErrorCode.SYSTEM_ERROR, "系统异常，请稍后重试");
    }

    /** 提取第一个字段校验错误的默认提示消息。 */
    private String firstFieldErrorMessage(BindException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        return fieldError != null && fieldError.getDefaultMessage() != null
                ? fieldError.getDefaultMessage() : "参数校验失败";
    }
}
