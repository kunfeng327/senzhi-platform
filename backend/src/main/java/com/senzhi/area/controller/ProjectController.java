package com.senzhi.area.controller;

import com.senzhi.area.service.ProjectService;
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
 * 调查项目（/api/projects）。任务本身由任务模块（/api/tasks）提供，这里只维护项目与成员。
 */
@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService service;

    public ProjectController(ProjectService service) {
        this.service = service;
    }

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

    /** 维护项目成员 {userIds:[...]}，返回最新成员列表 */
    @PostMapping("/{id}/members")
    public ApiResponse<List<Map<String, Object>>> saveMembers(@PathVariable Long id,
                                                               @RequestBody Map<String, Object> body) {
        return ApiResponse.success("成员已更新", service.saveMembers(id, body));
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
}
