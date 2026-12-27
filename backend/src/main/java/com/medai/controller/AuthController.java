package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.result.Result;
import com.medai.dto.auth.LoginReq;
import com.medai.dto.auth.LoginVO;
import com.medai.dto.auth.UpdatePasswordReq;
import com.medai.dto.auth.UpdateProfileReq;
import com.medai.dto.auth.UserInfoVO;
import com.medai.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证与个人账号控制器（成员 A）。
 *
 * <p>仅负责参数校验与路由分发；除 /api/auth/login 由拦截器放行外，其余接口需携带有效 JWT。</p>
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    /**
     * 构造认证控制器。
     *
     * @param authService 认证服务
     */
    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 用户登录（无需 Token）。
     *
     * @param req 登录账号与密码
     * @return JWT 令牌与用户信息
     */
    @PostMapping("/login")
    @OperationLog(module = "认证管理", action = "用户登录")
    public Result<LoginVO> login(@Valid @RequestBody LoginReq req) {
        return Result.ok("登录成功", authService.login(req));
    }

    /**
     * 获取当前登录用户信息。
     *
     * @return 当前用户资料
     */
    @GetMapping("/me")
    public Result<UserInfoVO> me() {
        return Result.ok(authService.getCurrentUserInfo());
    }

    /**
     * 修改当前登录用户个人资料。
     *
     * @param req 个人资料修改参数
     * @return 更新后的用户资料
     */
    @PutMapping("/profile")
    @OperationLog(module = "认证管理", action = "修改个人资料")
    public Result<UserInfoVO> updateProfile(@Valid @RequestBody UpdateProfileReq req) {
        return Result.ok("修改成功", authService.updateProfile(req));
    }

    /**
     * 修改当前登录用户密码。
     *
     * @param req 原密码与新密码
     * @return 修改结果提示
     */
    @PutMapping("/password")
    @OperationLog(module = "认证管理", action = "修改密码")
    public Result<Void> updatePassword(@Valid @RequestBody UpdatePasswordReq req) {
        authService.updatePassword(req);
        return Result.ok("密码修改成功", null);
    }
}
