package com.medai.common.exception;

/**
 * 业务异常类：携带业务错误码与中文提示信息。
 *
 * <p>由 {@link GlobalExceptionHandler} 统一捕获并转换为 {@code Result.fail(code, message)}。</p>
 */
public class BusinessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 业务错误码（400/401/403/404/409/500/502/504 等） */
    private final int code;
    /** 可选结构化错误数据（如 409 冲突类型详情），默认 null */
    private final Object data;

    /**
     * 构造业务异常。
     *
     * @param code    业务错误码
     * @param message 错误提示信息
     */
    public BusinessException(int code, String message) {
        this(code, message, null);
    }

    /**
     * 构造携带结构化错误载荷的业务异常。
     *
     * @param code    业务错误码
     * @param message 错误提示信息
     * @param data    结构化错误数据
     */
    public BusinessException(int code, String message, Object data) {
        super(message);
        this.code = code;
        this.data = data;
    }

    /**
     * 获取业务错误码。
     *
     * @return int 类型业务状态码
     */
    public int getCode() {
        return code;
    }

    /**
     * 获取可选结构化错误数据。
     *
     * @return 结构化错误对象，未设置时返回 null
     */
    public Object getData() {
        return data;
    }
}
