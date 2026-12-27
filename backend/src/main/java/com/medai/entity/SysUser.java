package com.medai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 系统用户实体（对应表 sys_user）。严禁直接作为接口响应返回（含 passwordHash）。
 */
@Data
@TableName("sys_user")
public class SysUser implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 用户主键 ID */
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 登录账号（唯一） */
    private String username;
    /** BCrypt 密码哈希 */
    private String passwordHash;
    /** 真实姓名 */
    private String realName;
    /** 所属科室 */
    private String department;
    /** 职称 */
    private String title;
    /** 联系电话 */
    private String phone;
    /** 角色：ADMIN / DOCTOR */
    private String role;
    /** 状态：1 启用，0 禁用 */
    private Integer status;
    /** 创建时间 */
    private LocalDateTime createdAt;
    /** 更新时间 */
    private LocalDateTime updatedAt;
}
