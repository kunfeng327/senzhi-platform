package com.senzhi.community.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import com.senzhi.community.entity.Comment;
import com.senzhi.community.entity.Report;
import com.senzhi.community.mapper.ReportMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** 举报：登录用户举报帖子或评论，管理员处理；确认违规时可同时下架帖子、隐藏评论 */
@Service
public class ReportService {

    private final ReportMapper reportMapper;
    private final PostService postService;
    private final CommentService commentService;
    private final NotificationService notificationService;

    public ReportService(ReportMapper reportMapper, PostService postService,
                         CommentService commentService, NotificationService notificationService) {
        this.reportMapper = reportMapper;
        this.postService = postService;
        this.commentService = commentService;
        this.notificationService = notificationService;
    }

    /** 举报：同一用户对同一内容只能有一条未处理的举报，被举报内容须仍公开可见 */
    @OpLog(value = "举报内容", bizType = "REPORT")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        String targetType = String.valueOf(body.get("targetType"));
        if (!"POST".equals(targetType) && !"COMMENT".equals(targetType)) {
            throw BizException.badRequest("举报对象只能是分享或评论");
        }
        Long targetId = Queries.longOf(PostService.str(body.get("targetId")), "举报对象");
        if (targetId == null) {
            throw BizException.badRequest("举报对象不能为空");
        }
        String reason = Queries.require(PostService.str(body.get("reason")), "举报原因");
        if (reason.length() > 500) {
            throw BizException.badRequest("举报原因不能超过500个字符");
        }
        if ("POST".equals(targetType)) {
            postService.requirePublished(targetId);
        } else {
            Comment c = commentService.get(targetId);
            if (!"PUBLISHED".equals(c.getStatus())) {
                throw BizException.badRequest("该评论已不可见，无需举报");
            }
        }
        if (reportMapper.countPendingOf(me.getId(), targetType, targetId) > 0) {
            throw BizException.conflict("您已举报过该内容，请等待处理");
        }
        Report r = new Report();
        r.setTargetType(targetType);
        r.setTargetId(targetId);
        r.setReporterId(me.getId());
        r.setReason(reason);
        r.setStatus("PENDING");
        reportMapper.insert(r);
        return r.getId();
    }

    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Current.requireAdmin("仅管理员可处理举报");
        Map<String, Object> p = Queries.params(request);
        p.put("scope", Scope.all());
        return pageBy(p);
    }

    /** 按给定条件分页查询举报，供审核台复用 */
    public PageResult<Map<String, Object>> pageBy(Map<String, Object> p) {
        return PageResult.of(p, () -> reportMapper.count(p), page -> reportMapper.page(p));
    }

    /**
     * 处理举报：DISMISS 不予处理；OFFLINE 下架被举报帖子；HIDE 隐藏被举报评论。
     * 处理结果写入 handle_opinion、handler_id、handled_at，并通知举报人。
     */
    @OpLog(value = "处理举报", bizType = "REPORT")
    @Transactional(rollbackFor = Exception.class)
    public void handle(Long id, String action, String opinion) {
        LoginUser me = Current.requireAdmin("仅管理员可处理举报");
        Report r = id == null ? null : reportMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("举报不存在");
        }
        if (!"PENDING".equals(r.getStatus())) {
            throw BizException.conflict("该举报已处理");
        }
        boolean punish = !"DISMISS".equals(action);
        if (punish && (opinion == null || opinion.isBlank())) {
            throw BizException.badRequest("确认违规并处理时须填写处理原因");
        }
        String result;
        if ("OFFLINE".equals(action) && "POST".equals(r.getTargetType())) {
            postService.offline(postService.get(r.getTargetId()), me, "举报确认违规：" + opinion);
            result = "被举报的分享已下架";
        } else if ("HIDE".equals(action) && "COMMENT".equals(r.getTargetType())) {
            commentService.hide(commentService.get(r.getTargetId()), me, "举报确认违规：" + opinion);
            result = "被举报的评论已隐藏";
        } else if ("DISMISS".equals(action)) {
            result = "经核实未发现违规，不予处理";
        } else {
            throw BizException.badRequest("处理方式与举报对象不匹配");
        }
        Map<String, Object> p = new java.util.HashMap<>();
        p.put("id", id);
        p.put("opinion", opinion == null || opinion.isBlank() ? result : opinion.trim());
        p.put("handlerId", me.getId());
        p.put("handledAt", new Date());
        reportMapper.markHandled(p);
        postService.record("REPORT", id, me.getId(), action, p.get("opinion").toString());
        notificationService.send(r.getReporterId(), me.getId(), "COMMUNITY_REPORT", id,
                "您的举报已处理：" + p.get("opinion"));
    }

    /** 只有已处理的举报才能删除，待处理的须先给出处理结论 */
    public String deleteReason(Long id) {
        Current.requireAdmin("仅管理员可处理举报");
        Report r = id == null ? null : reportMapper.selectById(id);
        if (r == null) {
            return "举报不存在";
        }
        return "HANDLED".equals(r.getStatus()) ? null : "待处理的举报须先处理，不能删除";
    }

    @OpLog(value = "删除举报记录", bizType = "REPORT")
    public void delete(Long id) {
        String reason = deleteReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        reportMapper.deleteHandled(id);
    }

    @OpLog(value = "批量删除举报记录", bizType = "REPORT")
    public BatchResult batchDelete(List<Long> ids) {
        return BatchResult.run(ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }
}
