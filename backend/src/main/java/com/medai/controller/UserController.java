package com.medai.controller;

import com.medai.common.annotation.OperationLog;
import com.medai.common.annotation.RequireAdmin;
import com.medai.common.result.PageResult;
import com.medai.common.result.Result;
import com.medai.dto.auth.UserInfoVO;
import com.medai.dto.user.CreateUserReq;
import com.medai.dto.user.UpdateUserReq;
import com.medai.dto.user.UpdateUserStatusReq;
import com.medai.dto.user.UserQueryReq;
import com.medai.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户管理控制器（成员 A：类级 @RequireAdmin，仅管理员可访问，医生越权返回 403）。
 */
@RequireAdmin
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    /**
     * 构造用户管理控制器。
     *
     * @param userService 用户管理服务
     */
    public UserController(UserService userService) {
        this.userService = userService;
    }

    /**
     * 分页查询用户列表（支持账号/姓名关键字、科室、状态筛选）。
     */
    @GetMapping("")
    public Result<PageResult<UserInfoVO>> pageUsers(
            @RequestParam(defaultValue = "1") Long pageNum,
            @RequestParam(defaultValue = "10") Long pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) Integer status) {
        UserQueryReq query = new UserQueryReq();
        query.setPageNum(pageNum);
        query.setPageSize(pageSize);
        query.setKeyword(keyword);
        query.setDepartment(department);
        query.setStatus(status);
        return Result.ok(userService.pageUsers(query));
    }

    /**
     * 新增用户账号（用户名重复返回 409）。
     */
    @PostMapping("")
    @OperationLog(module = "用户管理", action = "新增用户")
    public Result<UserInfoVO> createUser(@Valid @RequestBody CreateUserReq req) {
        return Result.ok("创建成功", userService.createUser(req));
    }

    /**
     * 修改指定用户资料与角色（不含密码）。
     */
    @PutMapping("/{id}")
    @OperationLog(module = "用户管理", action = "修改用户")
    public Result<UserInfoVO> updateUser(@PathVariable Long id, @Valid @RequestBody UpdateUserReq req) {
        return Result.ok("修改成功", userService.updateUser(id, req));
    }

    /**
     * 启用或禁用指定用户（禁止禁用当前登录管理员自己）。
     */
    @PatchMapping("/{id}/status")
    @OperationLog(module = "用户管理", action = "启用/禁用用户")
    public Result<Void> updateUserStatus(@PathVariable Long id, @Valid @RequestBody UpdateUserStatusReq req) {
        userService.updateUserStatus(id, req);
        return Result.ok("状态更新成功", null);
    }

    /**
     * 重置指定用户密码为初始密码 123456。
     */
    @PostMapping("/{id}/reset-password")
    @OperationLog(module = "用户管理", action = "重置用户密码")
    public Result<Void> resetPassword(@PathVariable Long id) {
        userService.resetPassword(id);
        return Result.ok("密码已重置为 123456", null);
    }
}
