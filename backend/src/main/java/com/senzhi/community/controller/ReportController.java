package com.senzhi.community.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.community.service.ReportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/** 举报（/api/community/reports）：登录用户可举报，处理与删除仅管理员 */
@RestController
@RequestMapping("/api/community/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /** 请求体：{targetType: POST|COMMENT, targetId, reason} */
    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("举报已提交，等待处理", Map.of("id", reportService.create(body)));
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(reportService.page(request));
    }

    /** 请求体：{action: DISMISS|OFFLINE|HIDE, opinion} */
    @PostMapping("/{id}/handle")
    public ApiResponse<Void> handle(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        reportService.handle(id, String.valueOf(body.get("action")),
                body.get("opinion") == null ? null : String.valueOf(body.get("opinion")));
        return ApiResponse.message("举报已处理");
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        reportService.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", reportService.batchDelete(body.get("ids")));
    }
}
