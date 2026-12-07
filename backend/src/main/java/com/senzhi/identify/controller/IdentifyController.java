package com.senzhi.identify.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.identify.service.IdentifyService;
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
 * 识图知音（/api/identify）：任务提交、历史查询、重新提交、申请专家确认。
 * 全部接口须登录，数据归属在 Service 中校验。
 */
@RestController
@RequestMapping("/api/identify")
public class IdentifyController {

    private final IdentifyService identifyService;

    public IdentifyController(IdentifyService identifyService) {
        this.identifyService = identifyService;
    }

    /** 先经 /api/files/upload 取得附件 id，再创建任务并同步识别 */
    @PostMapping("/tasks")
    public ApiResponse<Map<String, Object>> createTask(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("识别完成", Map.of("id", identifyService.create(body)));
    }

    @GetMapping("/tasks")
    public ApiResponse<PageResult<Map<String, Object>>> tasks(HttpServletRequest request) {
        return ApiResponse.success(identifyService.page(request));
    }

    @GetMapping("/tasks/{id}")
    public ApiResponse<Map<String, Object>> task(@PathVariable Long id) {
        return ApiResponse.success(identifyService.detail(id));
    }

    @PostMapping("/tasks/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", identifyService.batchDelete(body.get("ids")));
    }

    @PostMapping("/tasks/{id}/resubmit")
    public ApiResponse<Map<String, Object>> resubmit(@PathVariable Long id) {
        return ApiResponse.success("已重新提交", Map.of("id", identifyService.resubmit(id)));
    }

    @PostMapping("/tasks/{id}/request-review")
    public ApiResponse<Void> requestReview(@PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        identifyService.requestReview(id, body);
        return ApiResponse.message("已提交专家复核，等待专家确认");
    }

    @PostMapping("/tasks/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        identifyService.delete(id);
        return ApiResponse.message("删除成功");
    }
}
