package com.medai.service;

import com.medai.dto.auth.LoginReq;
import com.medai.dto.auth.LoginVO;
import com.medai.dto.auth.UpdatePasswordReq;
import com.medai.dto.auth.UpdateProfileReq;
import com.medai.dto.auth.UserInfoVO;

/**
 * 认证与个人账号服务接口（成员 A：登录、当前用户信息、个人资料与密码维护）。
 */
public interface AuthService {

    /**
     * 账号密码登录：校验账号存在、BCrypt 密码匹配且状态启用，签发 JWT。
     *
     * @param req 登录请求（用户名、密码）
     * @return 登录响应（token、expiresIn、脱敏后的用户信息）
     */
    LoginVO login(LoginReq req);

    /**
     * 查询当前登录用户的最新资料。
     *
     * @return 当前用户信息 VO
     */
    UserInfoVO getCurrentUserInfo();

    /**
     * 修改当前登录用户的个人资料（手机号传 null 或脱敏值时不覆盖原号码）。
     *
     * @param req 个人资料修改请求
     * @return 修改后的最新用户信息 VO
     */
    UserInfoVO updateProfile(UpdateProfileReq req);

    /**
     * 修改当前登录用户的密码（需原密码 BCrypt 校验通过）。
     *
     * @param req 修改密码请求（原密码、新密码）
     */
    void updatePassword(UpdatePasswordReq req);
}
