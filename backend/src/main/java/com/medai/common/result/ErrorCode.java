package com.medai.common.result;

/**
 * 全局统一业务状态码常量（对应统一响应体中的 code 字段）。
 *
 * <p>与 {@link com.medai.common.exception.BusinessException} 的 int code 构造参数直接配套使用。</p>
 */
public final class ErrorCode {

    private ErrorCode() {
    }

    /** 成功 */
    public static final int SUCCESS = 200;
    /** 参数校验失败 */
    public static final int BAD_REQUEST = 400;
    /** 未登录或 Token 过期 */
    public static final int UNAUTHORIZED = 401;
    /** 无权限或数据越权 */
    public static final int FORBIDDEN = 403;
    /** 资源不存在 */
    public static final int NOT_FOUND = 404;
    /** 状态冲突（如重复分析未确认） */
    public static final int CONFLICT = 409;
    /** 系统内部错误 */
    public static final int SYSTEM_ERROR = 500;
    /** DeepSeek 调用异常 */
    public static final int AI_ERROR = 502;
    /** DeepSeek 调用超时 */
    public static final int AI_TIMEOUT = 504;
}
