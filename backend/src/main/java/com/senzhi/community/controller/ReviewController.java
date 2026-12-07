package com.senzhi.community.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.community.service.ReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/** 内容审核（/api/community/pending、/api/community/review）：仅管理员 */
@RestController
@RequestMapping("/api/community")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    /** 待审核内容：kind=ALL|POST|REPORT，POST 可再用 postKind=NEW|EDIT 区分新帖与修改 */
    @GetMapping("/pending")
    public ApiResponse<Object> pending(HttpServletRequest request) {
        return ApiResponse.success(reviewService.pending(request));
    }

    /** 请求体：{targetType: POST|COMMENT|REPORT, targetId, action: APPROVE|REJECT|OFFLINE|HIDE|DISMISS, opinion} */
    @PostMapping("/review")
    public ApiResponse<Void> review(@RequestBody Map<String, Object> body) {
        reviewService.review(body);
        return ApiResponse.message("审核完成");
    }
}
