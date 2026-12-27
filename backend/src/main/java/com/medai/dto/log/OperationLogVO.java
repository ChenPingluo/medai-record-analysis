package com.medai.dto.log;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 操作与异常日志响应对象（对齐 docs/05 §2.4 字段契约）。
 */
@Data
public class OperationLogVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 日志主键 ID */
    private Long id;
    /** 请求追踪 ID */
    private String requestId;
    /** 操作人账号 */
    private String username;
    /** 功能模块名 */
    private String module;
    /** 操作描述 */
    private String action;
    /** HTTP 请求方法 */
    private String httpMethod;
    /** 请求 URI */
    private String requestUri;
    /** 客户端 IP */
    private String requestIp;
    /** 结果状态：SUCCESS / FAIL */
    private String status;
    /** 接口耗时（毫秒） */
    private Integer costMs;
    /** 异常或失败摘要 */
    private String errorMsg;
    /** 记录时间 */
    private LocalDateTime createdAt;
}
