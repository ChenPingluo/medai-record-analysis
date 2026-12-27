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

    /**
     * 构造业务异常。
     *
     * @param code    业务错误码
     * @param message 错误提示信息
     */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 获取业务错误码。
     *
     * @return int 类型业务状态码
     */
    public int getCode() {
        return code;
    }
}
