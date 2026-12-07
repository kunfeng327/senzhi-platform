package com.senzhi.task.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.task.service.TaskService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 调查任务接口（/api/tasks）：任务维护、计划点位、GPS 到达核验、成果验收与导出。
 * 查询用 GET，写入用 POST（JSON 请求体）；权限与状态校验在 TaskService 中完成。
 */
@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    // ---------------- A. 任务 ----------------

    /** 任务列表；scope=my 为我参与的任务，支持 kw/status/priority/execType/areaId/zoneId/projectId/leaderId 筛选 */
    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(service.page(request));
    }

    /** 任务详情：任务、成员、计划点位、进度、打卡数、验收记录及当前用户可做的操作 */
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(service.detail(id));
    }

    /** 新增任务：系统管理员或本单位管理者 */
    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("新增成功", Map.of("id", service.create(body)));
    }

    /** 修改任务：仅草稿或已退回可改 */
    @PostMapping("/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.update(id, body);
        return ApiResponse.message("保存成功");
    }

    /** 下发任务：草稿 → 已下发，并通知负责人与执行人 */
    @PostMapping("/{id}/publish")
    public ApiResponse<Void> publish(@PathVariable Long id) {
        service.publish(id);
        return ApiResponse.message("任务已下发");
    }

    /** 开始任务：负责人或执行人 */
    @PostMapping("/{id}/start")
    public ApiResponse<Void> start(@PathVariable Long id) {
        service.start(id);
        return ApiResponse.message("任务已开始");
    }

    /** 提交验收：负责人或执行人，须已有到达核验成功的记录 */
    @PostMapping("/{id}/submit")
    public ApiResponse<Void> submit(@PathVariable Long id) {
        service.submit(id);
        return ApiResponse.message("已提交验收");
    }

    /** 取消任务 {reason}：管理者或系统管理员 */
    @PostMapping("/{id}/cancel")
    public ApiResponse<Void> cancel(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.cancel(id, body);
        return ApiResponse.message("任务已取消");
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

    /** 维护执行人 {userIds:[]}：一个任务一名执行人，空数组表示清空 */
    @PostMapping("/{id}/members")
    public ApiResponse<Void> members(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.saveMembers(id, body);
        return ApiResponse.message("执行人已更新");
    }

    // ---------------- B. 计划点位与到达核验 ----------------

    @PostMapping("/{id}/points")
    public ApiResponse<Map<String, Object>> addPoint(@PathVariable Long id,
                                                     @RequestBody Map<String, Object> body) {
        return ApiResponse.success("点位已添加", service.addPoint(id, body));
    }

    @PostMapping("/api/task-points/{pointId}/update")
    public ApiResponse<Map<String, Object>> updatePoint(@PathVariable Long pointId,
                                                        @RequestBody Map<String, Object> body) {
        service.updatePoint(pointId, body);
        return ApiResponse.success("点位已更新", service.point(pointId));
    }

    /** 单个点位详情（任务可见者可查） */
    @GetMapping("/api/task-points/{pointId}")
    public ApiResponse<Map<String, Object>> point(@PathVariable Long pointId) {
        return ApiResponse.success(service.point(pointId));
    }

    /** 删除点位：未打卡的点位才可删 */
    @PostMapping("/api/task-points/{pointId}/delete")
    public ApiResponse<Void> deletePoint(@PathVariable Long pointId) {
        service.deletePoint(pointId);
        return ApiResponse.message("点位已删除");
    }

    /**
     * 到达核验。到达成功返回 200；精度不足、超出范围（仍记录）、30 分钟内重复打卡返回 409，
     * data 为已有或本次的核验记录。
     */
    @PostMapping("/{id}/checkin")
    public ResponseEntity<ApiResponse<Map<String, Object>>> checkin(@PathVariable Long id,
                                                                   @RequestBody Map<String, Object> body) {
        Map<String, Object> r = service.checkin(id, body);
        String message = String.valueOf(r.get("message"));
        Map<String, Object> record = (Map<String, Object>) r.get("record");
        if ("NORMAL".equals(r.get("result"))) {
            return ResponseEntity.ok(ApiResponse.success(message, record));
        }
        return ResponseEntity.status(409).body(new ApiResponse<>(409, message, record));
    }

    /** 打卡记录列表 */
    @GetMapping("/{id}/checkins")
    public ApiResponse<List<Map<String, Object>>> checkins(@PathVariable Long id) {
        return ApiResponse.success(service.visits(id));
    }

    // ---------------- C. 核验进度 ----------------

    /** 核验进度：已到达点位 / 计划点位，百分比四舍五入 */
    @GetMapping("/{id}/progress")
    public ApiResponse<Map<String, Object>> progress(@PathVariable Long id) {
        return ApiResponse.success(service.progress(id));
    }

    // ---------------- D. 成果验收 ----------------

    /** 验收 {conclusion: ACCEPT|REJECT, opinion}：系统管理员或本单位管理者 */
    @PostMapping("/{id}/accept")
    public ApiResponse<Void> accept(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        service.accept(id, body);
        return ApiResponse.message("验收完成");
    }

    /** 待验收列表：系统管理员或单位管理者 */
    @GetMapping("/acceptance/pending")
    public ApiResponse<PageResult<Map<String, Object>>> pending(HttpServletRequest request) {
        return ApiResponse.success(service.pending(request));
    }

    /** 验收历史 */
    @GetMapping("/{id}/acceptances")
    public ApiResponse<List<Map<String, Object>>> acceptances(@PathVariable Long id) {
        return ApiResponse.success(service.acceptances(id));
    }

    /** 工作量统计：每个成员的打卡数、到达数与首末时间 */
    @GetMapping("/{id}/stats")
    public ApiResponse<Map<String, Object>> stats(@PathVariable Long id) {
        return ApiResponse.success(service.stats(id));
    }

    /**
     * 导出成果与打卡明细。CSV 为 UTF-8 带 BOM；工程未集成 POI，format=xlsx 时同样导出 CSV
     * （文件后缀 .csv，并以响应头 X-Export-Note 说明）。
     */
    @GetMapping("/{id}/export")
    public ResponseEntity<ByteArrayResource> export(@PathVariable Long id,
                                                    @RequestParam(defaultValue = "csv") String format) {
        Map<String, Object> out = service.exportCsv(id, format);
        String name = String.valueOf(out.get("name"));
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(name, StandardCharsets.UTF_8).build();
        byte[] content = (byte[]) out.get("content");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .header("X-Export-Note", "POI is not bundled in this project; xlsx requests are exported as CSV")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .contentLength(content.length)
                .body(new ByteArrayResource(content));
    }
}
