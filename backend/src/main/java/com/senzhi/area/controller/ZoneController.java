package com.senzhi.area.controller;

import com.senzhi.area.service.ZoneService;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.util.BatchResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 作业分区：列表按作业区查询（/api/areas/{id}/zones），维护按分区 id（/api/zones/...）。
 */
@RestController
public class ZoneController {

    private final ZoneService service;

    public ZoneController(ZoneService service) {
        this.service = service;
    }

    @GetMapping("/api/areas/{id}/zones")
    public ApiResponse<List<Map<String, Object>>> list(@PathVariable Long id) {
        return ApiResponse.success(service.list(id));
    }

    @PostMapping("/api/areas/{areaId}/zones")
    public ApiResponse<Map<String, Object>> create(@PathVariable Long areaId,
                                                   @RequestBody Map<String, Object> body) {
        return ApiResponse.success("分区已新增", Map.of("id", service.create(areaId, body)));
    }

    @PostMapping("/api/zones/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.update(id, body);
        return ApiResponse.message("保存成功，边界变更已生成新版本");
    }

    @PostMapping("/api/zones/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", service.batchDelete(body.get("ids")));
    }

    /** 分区边界版本历史 */
    @GetMapping("/api/zones/{id}/versions")
    public ApiResponse<List<Map<String, Object>>> versions(@PathVariable Long id) {
        return ApiResponse.success(service.versions(id));
    }

    @PostMapping("/api/zones/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.message("删除成功");
    }
}
