package com.senzhi.community.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.FileService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.Queries;
import com.senzhi.community.entity.Comment;
import com.senzhi.community.entity.Post;
import com.senzhi.community.mapper.PostMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;

/**
 * 内容审核台：待审核帖子、已公开帖子的待审核修改、待处理举报的查询与统一审核入口。
 * 每次审核都写入 content_review，并通知作者。
 */
@Service("communityReviewService")
public class ReviewService {

    private final PostMapper postMapper;
    private final PostService postService;
    private final CommentService commentService;
    private final ReportService reportService;
    private final FileService fileService;

    public ReviewService(PostMapper postMapper, PostService postService,
                         CommentService commentService, ReportService reportService,
                         FileService fileService) {
        this.postMapper = postMapper;
        this.postService = postService;
        this.commentService = commentService;
        this.reportService = reportService;
        this.fileService = fileService;
    }

    /**
     * 待审核内容。kind=ALL（默认）返回 {posts, reports} 两组分页；
     * kind=POST 只返回待审核帖子（再用 postKind=NEW|EDIT 区分新帖与已公开帖子的修改）；kind=REPORT 只返回待处理举报。
     */
    public Object pending(HttpServletRequest request) {
        Current.requireAdmin("仅管理员可进行内容审核");
        String kind = request.getParameter("kind");
        kind = kind == null || kind.isBlank() ? "ALL" : kind.trim().toUpperCase(Locale.ROOT);
        switch (kind) {
            case "POST":
                return pendingPosts(request);
            case "REPORT":
                return reportService.pageBy(pendingReports(request));
            case "ALL":
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("posts", pendingPosts(request));
                out.put("reports", reportService.pageBy(pendingReports(request)));
                return out;
            default:
                throw BizException.badRequest("kind 只能是 POST、REPORT 或 ALL");
        }
    }

    /** 待处理举报的查询参数：关键词与分页，状态固定为 PENDING */
    private Map<String, Object> pendingReports(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        p.put("status", "PENDING");
        p.put("scope", Scope.all());
        return p;
    }

    private PageResult<Map<String, Object>> pendingPosts(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        p.put("scope", Scope.all());
        // postKind=NEW 仅新提交的帖子，EDIT 仅已公开帖子的待审核修改
        Object pk = p.get("postKind");
        p.put("kind", pk == null ? null : String.valueOf(pk).trim().toUpperCase(Locale.ROOT));
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> postMapper.countPending(p), page -> postMapper.pendingPage(p));
        fileService.decorate(result.getList(), "image_stored", "cover_url");
        return result;
    }

    /** 统一审核入口：POST 的 APPROVE/REJECT/OFFLINE，COMMENT 的 HIDE，REPORT 的 DISMISS/OFFLINE/HIDE */
    @OpLog(value = "内容审核", bizType = "CONTENT_REVIEW")
    @Transactional(rollbackFor = Exception.class)
    public void review(Map<String, Object> body) {
        LoginUser me = Current.requireAdmin("仅管理员可进行内容审核");
        String targetType = String.valueOf(body.get("targetType"));
        String action = String.valueOf(body.get("action"));
        Long targetId = Queries.longOf(PostService.str(body.get("targetId")), "审核对象");
        if (targetId == null) {
            throw BizException.badRequest("审核对象不能为空");
        }
        String opinion = Queries.optional(PostService.str(body.get("opinion")), 500, "审核意见");
        switch (targetType + ":" + action) {
            case "POST:APPROVE" -> {
                // 有待审核修改时替换公开版本，否则发布新帖
                Post post = postService.get(targetId);
                if (!"PENDING".equals(post.getStatus()) && !Integer.valueOf(1).equals(post.getHasPending())) {
                    throw BizException.conflict("该帖子没有待审核的内容");
                }
                postService.publish(post, me);
                postService.record("POST", targetId, me.getId(), "APPROVE", opinion);
            }
            case "POST:REJECT" -> {
                // 退回必须填写原因，便于作者修改后重新提交
                postService.reject(postService.get(targetId), me, required(opinion, "退回须填写原因"));
            }
            case "POST:OFFLINE" -> {
                postService.offline(postService.get(targetId), me, required(opinion, "下架须填写原因"));
            }
            case "COMMENT:HIDE" -> {
                Comment c = commentService.get(targetId);
                if ("HIDDEN".equals(c.getStatus())) {
                    throw BizException.conflict("该评论已隐藏");
                }
                commentService.hide(c, me, required(opinion, "隐藏评论须填写原因"));
            }
            case "REPORT:DISMISS", "REPORT:OFFLINE", "REPORT:HIDE", "REPORT:HANDLE" ->
                    reportService.handle(targetId, "HANDLE".equals(action) ? "DISMISS" : action, opinion);
            default -> throw BizException.badRequest("审核对象与操作不匹配");
        }
    }

    private String required(String opinion, String message) {
        if (opinion == null || opinion.isBlank()) {
            throw BizException.badRequest(message);
        }
        return opinion;
    }
}
