package com.medai.common.result;

import lombok.Data;
import org.slf4j.MDC;

import java.io.Serializable;

/**
 * 统一 API 响应包装体。
 *
 * <p>格式：{ code, message, data, requestId }，其中 requestId 自动从当前线程 MDC 中获取。</p>
 *
 * @param <T> 业务数据类型
 */
@Data
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 业务状态码（200 成功，其余见 {@link ErrorCode}） */
    private int code;
    /** 提示信息 */
    private String message;
    /** 业务载荷 */
    private T data;
    /** 请求追踪 ID（来自 MDC） */
    private String requestId;

    /** 无参构造器（供 JSON 反序列化使用）。 */
    public Result() {
        this.requestId = MDC.get("requestId");
    }

    /**
     * 全参构造器，自动填充当前请求的 requestId。
     *
     * @param code    业务状态码
     * @param message 提示信息
     * @param data    业务数据
     */
    public Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.requestId = MDC.get("requestId");
    }

    /**
     * 构建成功响应（默认提示“操作成功”）。
     *
     * @param data 业务数据
     * @param <T>  数据类型
     * @return 成功响应体
     */
    public static <T> Result<T> ok(T data) {
        return new Result<>(ErrorCode.SUCCESS, "操作成功", data);
    }

    /**
     * 构建自定义提示信息的成功响应。
     *
     * @param message 提示信息
     * @param data    业务数据
     * @param <T>     数据类型
     * @return 成功响应体
     */
    public static <T> Result<T> ok(String message, T data) {
        return new Result<>(ErrorCode.SUCCESS, message, data);
    }

    /**
     * 构建无数据的成功响应（如删除、修改密码成功）。
     *
     * @param <T> 数据类型
     * @return 成功响应体
     */
    public static <T> Result<T> ok() {
        return new Result<>(ErrorCode.SUCCESS, "操作成功", null);
    }

    /**
     * 构建失败响应。
     *
     * @param code    业务错误码
     * @param message 错误提示信息
     * @param <T>     数据类型
     * @return 失败响应体
     */
    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null);
    }

    /**
     * 构建携带结构化错误载荷的失败响应（如 409 冲突详情）。
     *
     * @param code    业务错误码
     * @param message 错误提示信息
     * @param data    结构化错误数据
     * @param <T>     数据类型
     * @return 失败响应体
     */
    public static <T> Result<T> fail(int code, String message, T data) {
        return new Result<>(code, message, data);
    }
}
