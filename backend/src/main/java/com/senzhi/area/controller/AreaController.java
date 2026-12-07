package com.senzhi.area.controller;

import com.senzhi.area.service.AreaService;
import com.senzhi.common.auth.GuestAllowed;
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
 * 作业区（测区）/api/areas。
 * 列表、地图总览、下拉须登录；详情游客可访问，但未授权用户只得到模糊化范围。
 */
@RestController
@RequestMapping("/api/areas")
public class AreaController {

    private final AreaService service;

    public AreaController(AreaService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(service.page(request));
    }

    /** 地图总览：全部可见作业区的边界与中心 */
    @GetMapping("/map")
    public ApiResponse<List<Map<String, Object>>> map(HttpServletRequest request) {
        return ApiResponse.success(service.map(request));
    }

    /** 任务创建时选择作业区 */
    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options(HttpServletRequest request) {
        return ApiResponse.success(service.options(request));
    }

    @GuestAllowed
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(service.detail(id));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("新增成功", Map.of("id", service.create(body)));
    }

    /** 保存后返回最新详情，页面据此刷新边界与版本号 */
    @PostMapping("/{id}/update")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id,
                                                   @RequestBody Map<String, Object> body) {
        return ApiResponse.success("保存成功，边界变更已生成新版本", service.update(id, body));
    }

    @PostMapping("/{id}/status")
    public ApiResponse<Void> updateStatus(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.updateStatus(id, body.get("status") == null ? null : String.valueOf(body.get("status")));
        return ApiResponse.message("状态已更新");
    }

    /** 按历史版本还原边界（保存为新版本）{version} */
    @PostMapping("/{id}/versions/{version}/restore")
    public ApiResponse<Map<String, Object>> restoreVersion(@PathVariable Long id, @PathVariable Integer version) {
        return ApiResponse.success("已还原为新的边界版本", service.restoreVersion(id, version));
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
