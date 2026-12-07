package com.senzhi.auth.controller;

import com.senzhi.auth.service.UserService;
import com.senzhi.common.log.OpLogService;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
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
 * 账号与权限管理（/api/admin/users）及操作日志查询（/api/admin/logs）
 */
@RestController
@RequestMapping("/api/admin")
public class UserController {

    private final UserService userService;
    private final OpLogService opLogService;

    public UserController(UserService userService, OpLogService opLogService) {
        this.userService = userService;
        this.opLogService = opLogService;
    }

    @GetMapping("/users")
    public ApiResponse<PageResult<Map<String, Object>>> users(HttpServletRequest request) {
        return ApiResponse.success(userService.page(Queries.params(request)));
    }

    @PostMapping("/users")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        var user = userService.create(body);
        return ApiResponse.success("创建成功", Map.of("id", user.getId()));
    }

    @PostMapping("/users/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        userService.update(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/users/{id}/roles")
    public ApiResponse<Void> roles(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        userService.updateRoles(id, (String) body.get("roleCodes"));
        return ApiResponse.message("授权成功");
    }

    @PostMapping("/users/{id}/status")
    public ApiResponse<Void> status(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        userService.updateStatus(id, (String) body.get("status"));
        return ApiResponse.message("状态已更新");
    }

    @PostMapping("/users/{id}/reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        userService.resetPassword(id, (String) body.get("newPassword"));
        return ApiResponse.message("密码已重置");
    }

    @PostMapping("/users/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/users/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", userService.batchDelete(body.get("ids")));
    }

    @GetMapping("/logs")
    public ApiResponse<PageResult<Map<String, Object>>> logs(HttpServletRequest request) {
        com.senzhi.common.auth.Current.requireAdmin("仅管理员可查询系统日志");
        return ApiResponse.success(opLogService.page(Queries.params(request)));
    }

    /** 日志列表的删除表示归档，保留审计依据 */
    @PostMapping("/logs/batch-delete")
    public ApiResponse<BatchResult> archiveLogs(@RequestBody Map<String, List<Long>> body) {
        com.senzhi.common.auth.Current.requireAdmin("仅管理员可归档日志");
        return ApiResponse.success("归档完成", opLogService.archive(body.get("ids")));
    }

    @PostMapping("/logs/{id}/delete")
    public ApiResponse<BatchResult> archiveLog(@PathVariable Long id) {
        com.senzhi.common.auth.Current.requireAdmin("仅管理员可归档日志");
        return ApiResponse.success("已归档", opLogService.archive(List.of(id)));
    }

    /** 业务对象的历史操作：登录用户按各自权限查看相关业务时调用 */
    @GetMapping("/logs/recent")
    public ApiResponse<List<Map<String, Object>>> recent(@RequestParam String bizType,
                                                         @RequestParam Long targetId,
                                                         @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.success(opLogService.bizLogs(bizType, targetId, limit));
    }
}
