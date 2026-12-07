package com.senzhi.community.controller;

import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.community.service.CommentService;
import com.senzhi.community.service.PostService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/** 社区分享（/api/community/posts）。浏览类接口游客可用，发帖、评论、点赞须登录 */
@RestController
@RequestMapping("/api/community/posts")
public class PostController {

    private final PostService postService;
    private final CommentService commentService;

    public PostController(PostService postService, CommentService commentService) {
        this.postService = postService;
        this.commentService = commentService;
    }

    // ---------------- 帖子 ----------------

    /** 帖子列表：游客只见已发布；mine=1 返回本人全部状态；管理员可用 status 查全部 */
    @GuestAllowed
    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(postService.page(request));
    }

    @GuestAllowed
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(postService.detail(id));
    }

    /** 请求体：{title, category, content, observationId?, attachmentIds?, asDraft?} */
    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success(PostService.isDraftBody(body) ? "草稿已保存" : "已提交审核",
                Map.of("id", postService.create(body)));
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", postService.batchDelete(body.get("ids")));
    }

    @PostMapping("/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        postService.update(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/{id}/submit")
    public ApiResponse<Void> submit(@PathVariable Long id) {
        postService.submit(id);
        return ApiResponse.message("已提交审核");
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        postService.delete(id);
        return ApiResponse.message("删除成功");
    }

    // ---------------- 评论与点赞 ----------------

    @GuestAllowed
    @GetMapping("/{id}/comments")
    public ApiResponse<PageResult<Map<String, Object>>> comments(@PathVariable Long id,
                                                                 HttpServletRequest request) {
        return ApiResponse.success(commentService.pageOfPost(id, request));
    }

    @PostMapping("/{id}/comments")
    public ApiResponse<Map<String, Object>> addComment(@PathVariable Long id,
                                                       @RequestBody Map<String, Object> body) {
        return ApiResponse.success("评论成功", Map.of("id", commentService.add(id, body)));
    }

    /** 切换点赞，返回 {liked, likeCount} */
    @PostMapping("/{id}/like")
    public ApiResponse<Map<String, Object>> like(@PathVariable Long id) {
        return ApiResponse.success(commentService.toggleLike(id));
    }
}
