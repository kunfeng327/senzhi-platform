package com.senzhi.area.controller;

import com.senzhi.area.service.OrganizationService;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/**
 * 单位与单位成员（/api/organizations）。除下拉选项外，查询与维护权限见 OrganizationService。
 */
@RestController
@RequestMapping("/api/organizations")
public class OrganizationController {

    private final OrganizationService service;

    public OrganizationController(OrganizationService service) {
        this.service = service;
    }

    // ---------------- 单位 ----------------

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(service.page(request));
    }

    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options(HttpServletRequest request) {
        return ApiResponse.success(service.options(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(service.detail(id));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("新增成功", Map.of("id", service.create(body)));
    }

    @PostMapping("/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.update(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", service.batchDelete(body.get("ids")));
    }

    // ---------------- 成员 ----------------

    @GetMapping("/{id}/members")
    public ApiResponse<List<Map<String, Object>>> members(@PathVariable Long id) {
        return ApiResponse.success(service.members(id));
    }

    /** 全部有效用户下拉（系统管理员），用于为任意单位选择负责人 */
    @GetMapping("/users")
    public ApiResponse<List<Map<String, Object>>> userOptions() {
        return ApiResponse.success(service.userOptions());
    }

    /** 单位有效成员下拉，用于选择负责人 */
    @GetMapping("/{id}/member-options")
    public ApiResponse<List<Map<String, Object>>> memberOptions(@PathVariable Long id) {
        return ApiResponse.success(service.memberOptions(id));
    }

    @PostMapping("/{id}/members")
    public ApiResponse<Void> addMember(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.addMember(id, body);
        return ApiResponse.message("成员已添加");
    }

    @PostMapping("/{id}/members/{userId}/remove")
    public ApiResponse<Void> removeMember(@PathVariable Long id, @PathVariable Long userId) {
        service.removeMember(id, userId);
        return ApiResponse.message("该成员已移出单位");
    }
}
