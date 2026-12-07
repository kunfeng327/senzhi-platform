package com.senzhi.community.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.community.service.CommentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/** 评论管理（/api/community/comments）：删除接口本人或管理员可用，列表与批量删除仅管理员 */
@RestController
@RequestMapping("/api/community/comments")
public class CommentController {

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(commentService.page(request));
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", commentService.batchDelete(body.get("ids")));
    }

    /** 本人删除为逻辑删除，管理员删除为隐藏并写审核记录 */
    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        commentService.delete(id);
        return ApiResponse.message("删除成功");
    }
}
