package com.medai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.medai.common.context.UserContext;
import com.medai.common.exception.BusinessException;
import com.medai.common.result.ErrorCode;
import com.medai.common.util.DesensitizeUtil;
import com.medai.common.util.JwtUtil;
import com.medai.dto.auth.LoginReq;
import com.medai.dto.auth.LoginVO;
import com.medai.dto.auth.UpdatePasswordReq;
import com.medai.dto.auth.UpdateProfileReq;
import com.medai.dto.auth.UserInfoVO;
import com.medai.entity.SysUser;
import com.medai.mapper.SysUserMapper;
import com.medai.service.AuthService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 认证与个人账号服务实现（成员 A）。
 *
 * <p>注意：登录成功不在此处写 UserContext，避免放行接口无拦截器清理导致 ThreadLocal 残留；
 * 操作日志切面会从 LoginReq 参数提取账号、从 LoginVO.user.id 提取操作人 ID。</p>
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    private final SysUserMapper sysUserMapper;
    private final JwtUtil jwtUtil;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /** JWT 有效期（秒），默认 86400 秒（24 小时） */
    @Value("${jwt.expiration-seconds:86400}")
    private long expiresIn;

    /**
     * 构造认证服务实现。
     *
     * @param sysUserMapper 系统用户 Mapper
     * @param jwtUtil       JWT 工具类
     */
    public AuthServiceImpl(SysUserMapper sysUserMapper, JwtUtil jwtUtil) {
        this.sysUserMapper = sysUserMapper;
        this.jwtUtil = jwtUtil;
    }

    /**
     * 用户登录：统一模糊提示“用户名或密码错误”防账号枚举，禁用账号返回 403。
     *
     * @param req 登录请求
     * @return 登录成功响应
     */
    @Override
    public LoginVO login(LoginReq req) {
        String username = req.getUsername() == null ? "" : req.getUsername().trim();
        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)
        );

        // 账号不存在与密码错误统一返回 401，避免泄露账号是否存在
        if (user == null || user.getPasswordHash() == null
                || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            log.warn("用户登录失败（账号或密码不匹配）: username={}", username);
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "用户名或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            log.warn("禁用账号尝试登录: username={}", username);
            throw new BusinessException(ErrorCode.FORBIDDEN, "账号已被禁用，请联系管理员");
        }

        String token = jwtUtil.generateToken(
                user.getId(), user.getUsername(), user.getRole(), user.getRealName(), user.getDepartment());
        LoginVO loginVO = new LoginVO();
        loginVO.setToken(token);
        loginVO.setExpiresIn(expiresIn);
        loginVO.setUser(toUserInfoVO(user));
        log.info("用户登录成功: userId={}, username={}, role={}", user.getId(), user.getUsername(), user.getRole());
        return loginVO;
    }

    /**
     * 获取当前登录用户最新信息（按 UserContext 中的 userId 查库，而非直接信任 Token 旧声明）。
     */
    @Override
    public UserInfoVO getCurrentUserInfo() {
        return toUserInfoVO(getRequiredCurrentUser());
    }

    /**
     * 修改个人资料：手机号包含脱敏星号或为 null 时保留原号码。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserInfoVO updateProfile(UpdateProfileReq req) {
        SysUser current = getRequiredCurrentUser();
        SysUser update = new SysUser();
        update.setId(current.getId());
        update.setRealName(req.getRealName().trim());
        if (req.getDepartment() != null) {
            update.setDepartment(req.getDepartment().trim());
        }
        if (req.getTitle() != null) {
            update.setTitle(req.getTitle().trim());
        }
        // 脱敏回显值（含 *）或 null 不覆盖数据库原手机号；空字符串表示主动清空
        if (req.getPhone() != null && !req.getPhone().contains("*")) {
            update.setPhone(req.getPhone().trim());
        }
        update.setUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
        log.info("用户修改个人资料成功: userId={}", current.getId());
        return toUserInfoVO(sysUserMapper.selectById(current.getId()));
    }

    /**
     * 修改密码：校验原密码通过后使用 BCrypt 重新加密入库。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePassword(UpdatePasswordReq req) {
        SysUser current = getRequiredCurrentUser();
        if (current.getPasswordHash() == null
                || !passwordEncoder.matches(req.getOldPassword(), current.getPasswordHash())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "原密码不正确");
        }
        SysUser update = new SysUser();
        update.setId(current.getId());
        update.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        update.setUpdatedAt(LocalDateTime.now());
        sysUserMapper.updateById(update);
        log.info("用户修改密码成功: userId={}", current.getId());
    }

    /** 获取当前登录用户实体并校验存在性与启用状态。 */
    private SysUser getRequiredCurrentUser() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "账号已被禁用，请重新登录");
        }
        return user;
    }

    /** SysUser 实体转安全 UserInfoVO（剔除 passwordHash 并脱敏手机号）。 */
    private UserInfoVO toUserInfoVO(SysUser user) {
        UserInfoVO vo = new UserInfoVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setDepartment(user.getDepartment());
        vo.setTitle(user.getTitle());
        vo.setPhone(DesensitizeUtil.maskPhone(user.getPhone()));
        vo.setRole(user.getRole());
        vo.setStatus(user.getStatus());
        vo.setCreatedAt(user.getCreatedAt());
        return vo;
    }
}
