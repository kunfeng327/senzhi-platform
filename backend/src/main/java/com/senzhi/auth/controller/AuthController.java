package com.senzhi.auth.controller;

import com.senzhi.auth.service.AuthService;
import com.senzhi.auth.service.UserService;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.AuthInterceptor;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.Queries;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/**
 * 登录、注册、重置密码、个人信息（/api/auth）
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GuestAllowed
    @PostMapping("/register")
    public ApiResponse<Void> register(@RequestBody Map<String, String> body) {
        authService.register(body);
        return ApiResponse.message("注册成功，请登录");
    }

    @GuestAllowed
    @PostMapping("/login")
    public ApiResponse<LoginUser> login(@RequestBody Map<String, String> body,
                                        HttpServletRequest request) {
        return ApiResponse.success("登录成功",
                authService.login(body.get("username"), body.get("password"), request));
    }

    @GuestAllowed
    @PostMapping("/reset")
    public ApiResponse<Void> reset(@RequestBody Map<String, String> body) {
        authService.resetPassword(body);
        return ApiResponse.message("密码重置成功，请使用新密码登录");
    }

    @GuestAllowed
    @GetMapping("/question")
    public ApiResponse<Map<String, String>> question(@RequestParam String username) {
        return ApiResponse.success(Map.of("question", authService.questionOf(username)));
    }

    /** 退出系统：销毁会话 */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        authService.logout(request);
        return ApiResponse.message("已退出系统");
    }

    @GuestAllowed
    @GetMapping("/me")
    public ApiResponse<LoginUser> me() {
        return ApiResponse.success(Current.get());
    }

    /** 本人账号的详细资料（联系方式、密保问题），供个人资料页回显 */
    @GetMapping("/detail")
    public ApiResponse<Map<String, String>> detail() {
        return ApiResponse.success(authService.profileDetail(Current.require()));
    }

    @PostMapping("/profile")
    public ApiResponse<LoginUser> profile(@RequestBody Map<String, String> body) {
        return ApiResponse.success("保存成功", authService.updateProfile(body));
    }

    @PostMapping("/password")
    public ApiResponse<Void> password(@RequestBody Map<String, String> body) {
        authService.changeOwnPassword(body.get("oldPassword"), body.get("newPassword"));
        return ApiResponse.message("密码修改成功");
    }

    @PostMapping("/security")
    public ApiResponse<Void> security(@RequestBody Map<String, String> body) {
        authService.updateSecurity(body.get("securityQuestion"), body.get("securityAnswer"));
        return ApiResponse.message("安全问题修改成功");
    }

    @GetMapping("/roles")
    public ApiResponse<List<com.senzhi.auth.entity.Role>> roles() {
        return ApiResponse.success(authService.roles());
    }

    /** 用户下拉选项：可按角色、单位筛选 */
    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options(HttpServletRequest request) {
        return ApiResponse.success(authService.options(Queries.params(request)));
    }
}
