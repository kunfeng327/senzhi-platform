package com.senzhi.identify.controller;

import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.identify.service.ObservationService;
import com.senzhi.identify.service.ReviewService;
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
 * 观察记录与专家复核（/api/observations）。除公开列表外均须登录。
 */
@RestController
@RequestMapping("/api/observations")
public class ObservationController {

    private final ObservationService observationService;
    private final ReviewService reviewService;

    public ObservationController(ObservationService observationService, ReviewService reviewService) {
        this.observationService = observationService;
        this.reviewService = reviewService;
    }

    // ---------------- 观察记录 ----------------

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(observationService.page(request));
    }

    /** 游客可看：仅已通过复核且公开的记录，位置只到行政区 / 作业区 */
    @GuestAllowed
    @GetMapping("/public")
    public ApiResponse<PageResult<Map<String, Object>>> publicPage(HttpServletRequest request) {
        return ApiResponse.success(observationService.publicPage(request));
    }

    @GetMapping("/review-queue")
    public ApiResponse<PageResult<Map<String, Object>>> reviewQueue(HttpServletRequest request) {
        return ApiResponse.success(reviewService.page(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(observationService.detail(id));
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("新增成功", Map.of("id", observationService.create(body)));
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", observationService.batchDelete(body.get("ids")));
    }

    @PostMapping("/from-identify")
    public ApiResponse<Map<String, Object>> fromIdentify(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("已保存为观察记录", Map.of("id", observationService.fromIdentify(body)));
    }

    @PostMapping("/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        observationService.update(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<Void> submit(@PathVariable Long id) {
        observationService.submit(id);
        return ApiResponse.message("已提交");
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        observationService.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/{id}/attachments")
    public ApiResponse<Void> addAttachments(@PathVariable Long id,
                                            @RequestBody Map<String, Object> body) {
        observationService.addAttachments(id, body);
        return ApiResponse.message("样本已关联");
    }

    @PostMapping("/{id}/attachments/{sampleId}/remove")
    public ApiResponse<Void> removeAttachment(@PathVariable Long id, @PathVariable Long sampleId) {
        observationService.removeAttachment(id, sampleId);
        return ApiResponse.message("已解除关联，样本仍保留在样本库");
    }

    @PostMapping("/{id}/request-review")
    public ApiResponse<Void> requestReview(@PathVariable Long id,
                                           @RequestBody Map<String, Object> body) {
        observationService.requestReview(id, body);
        return ApiResponse.message("已提交专家复核，等待专家处理");
    }

    // ---------------- 专家复核 ----------------

    @PostMapping("/review")
    public ApiResponse<Void> review(@RequestBody Map<String, Object> body) {
        reviewService.review(body);
        return ApiResponse.message("复核完成");
    }
}
