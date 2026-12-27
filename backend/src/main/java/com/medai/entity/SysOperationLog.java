package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 系统操作与异常日志实体（对应表 sys_operation_log）。
 */
@Data
@TableName("sys_operation_log")
public class SysOperationLog implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 日志主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 请求追踪 ID */
    private String requestId;
    /** 操作人 ID（未登录可为空） */
    private Long userId;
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
    /** 异常摘要（最长 1000 字符） */
    private String errorMsg;
    /** 记录时间 */
    private LocalDateTime createdAt;
}
