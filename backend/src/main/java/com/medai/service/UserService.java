package com.medai.service;

import com.medai.common.result.PageResult;
import com.medai.dto.auth.UserInfoVO;
import com.medai.dto.user.CreateUserReq;
import com.medai.dto.user.UpdateUserReq;
import com.medai.dto.user.UpdateUserStatusReq;
import com.medai.dto.user.UserQueryReq;

/**
 * 用户管理服务接口（成员 A：仅管理员可用，Controller 层由 @RequireAdmin 统一拦截）。
 */
public interface UserService {

    /**
     * 分页查询用户列表（手机号脱敏，绝不包含密码哈希）。
     *
     * @param query 分页与筛选条件
     * @return 用户分页结果
     */
    PageResult<UserInfoVO> pageUsers(UserQueryReq query);

    /**
     * 新增用户：校验用户名唯一，设置默认科室、职称、角色与启用状态。
     *
     * @param req 新增用户请求
     * @return 新创建的用户信息 VO
     */
    UserInfoVO createUser(CreateUserReq req);

    /**
     * 修改用户资料与角色（不允许修改密码和登录账号，禁止降级当前登录管理员自己）。
     *
     * @param id  目标用户 ID
     * @param req 修改请求
     * @return 修改后的用户信息 VO
     */
    UserInfoVO updateUser(Long id, UpdateUserReq req);

    /**
     * 启用或禁用用户账号（禁止禁用当前登录的管理员自己）。
     *
     * @param id  目标用户 ID
     * @param req 状态请求（0 禁用 / 1 启用）
     */
    void updateUserStatus(Long id, UpdateUserStatusReq req);

    /**
     * 管理员重置指定用户密码为初始密码 123456（BCrypt 加密存储）。
     *
     * @param id 目标用户 ID
     */
    void resetPassword(Long id);
}
