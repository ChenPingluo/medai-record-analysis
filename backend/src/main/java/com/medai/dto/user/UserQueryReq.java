package com.medai.dto.user;

import lombok.Data;

import java.io.Serializable;

/**
 * 用户分页查询条件封装（供 Service 层统一接收筛选参数）。
 */
@Data
public class UserQueryReq implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前页码（默认 1） */
    private Long pageNum;
    /** 每页大小（默认 10，最大 100） */
    private Long pageSize;
    /** 搜索关键字（模糊匹配登录账号或真实姓名） */
    private String keyword;
    /** 所属科室（模糊匹配） */
    private String department;
    /** 账号状态：1 启用，0 禁用（null 表示全部） */
    private Integer status;
}
