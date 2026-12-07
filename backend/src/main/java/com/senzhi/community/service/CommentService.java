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
import com.senzhi.community.mapper.CommentMapper;
import com.senzhi.community.mapper.PostMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 帖子评论与点赞：均只能针对已公开的帖子，点赞按用户切换 */
@Service
public class CommentService {

    private final CommentMapper commentMapper;
    private final PostMapper postMapper;
    private final PostService postService;
    private final NotificationService notificationService;

    public CommentService(CommentMapper commentMapper, PostMapper postMapper,
                          PostService postService, NotificationService notificationService) {
        this.commentMapper = commentMapper;
        this.postMapper = postMapper;
        this.postService = postService;
        this.notificationService = notificationService;
    }

    /** 帖子的评论分页：仅已发布帖子的可见评论，游客可读 */
    public PageResult<Map<String, Object>> pageOfPost(Long postId, HttpServletRequest request) {
        postService.requirePublished(postId);
        Map<String, Object> p = Queries.params(request);
        return PageResult.of(p, () -> commentMapper.countVisible(postId),
                page -> commentMapper.listVisiblePage(postId, p));
    }

    /** 发表评论：登录用户对已发布帖子评论，发帖人收到站内通知 */
    @OpLog(value = "发表评论", bizType = "COMMENT")
    @Transactional(rollbackFor = Exception.class)
    public Long add(Long postId, Map<String, Object> body) {
        LoginUser me = Current.require();
        postService.requirePublished(postId);
        Map<String, Object> post = postMapper.selectRow(postId);
        String content = Queries.require(PostService.str(body.get("content")), "评论内容");
        if (content.length() > 500) {
            throw BizException.badRequest("评论不能超过500个字符");
        }
        Comment c = new Comment();
        c.setPostId(postId);
        c.setUserId(me.getId());
        c.setContent(content);
        c.setStatus("PUBLISHED");
        commentMapper.insert(c);
        Long authorId = ((Number) post.get("author_id")).longValue();
        if (!authorId.equals(me.getId())) {
            notificationService.send(authorId, me.getId(), "COMMUNITY_COMMENT", postId,
                    me.getDisplayName() + " 评论了您的分享「" + post.get("title") + "」");
        }
        return c.getId();
    }

    /** 本人只能删除自己的评论；管理员可删除全部评论 */
    public String deleteReason(Long id) {
        LoginUser me = Current.require();
        Comment c = id == null ? null : commentMapper.selectById(id);
        if (c == null) {
            return "评论不存在";
        }
        if (me.isAdmin() || me.getId().equals(c.getUserId())) {
            return null;
        }
        return "只能删除本人发表的评论";
    }

    /** 本人删除为逻辑删除；管理员删除为隐藏（HIDDEN）并写审核记录 */
    @OpLog(value = "删除评论", bizType = "COMMENT")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        LoginUser me = Current.require();
        String reason = deleteReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        Comment c = commentMapper.selectById(id);
        if (me.isAdmin() && !me.getId().equals(c.getUserId())) {
            hide(c, me, "管理员删除");
        } else {
            commentMapper.logicDelete(id);
        }
    }

    /** 管理端批量删除为逻辑删除，保留审核追溯依据 */
    @OpLog(value = "批量删除评论", bizType = "COMMENT")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDelete(List<Long> ids) {
        Long operatorId = Current.requireAdmin("仅管理员可管理评论").getId();
        return BatchResult.run(ids, id -> {
            Comment c = id == null ? null : commentMapper.selectById(id);
            if (c == null) {
                return "评论不存在";
            }
            commentMapper.logicDelete(id);
            postService.record("COMMENT", id, operatorId, "DELETE", "管理员批量删除");
            return null;
        });
    }

    /** 隐藏评论（管理员删除或举报确认违规时调用） */
    public void hide(Comment c, LoginUser operator, String opinion) {
        commentMapper.hide(c.getId());
        postService.record("COMMENT", c.getId(), operator.getId(), "HIDE", opinion);
    }

    /** 切换点赞：同一用户对同一帖子只保留一条有效点赞，依赖唯一约束 */
    @OpLog(value = "点赞分享", bizType = "POST_LIKE")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> toggleLike(Long postId) {
        LoginUser me = Current.require();
        postService.requirePublished(postId);
        // 已点赞时 INSERT IGNORE 不生效，此时取消点赞
        boolean liked = postMapper.insertLikeIgnore(postId, me.getId()) > 0;
        if (!liked) {
            postMapper.deleteLike(postId, me.getId());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("liked", liked);
        out.put("likeCount", postMapper.countLikes(postId));
        return out;
    }

    /** 管理员评论管理：按状态、关键词分页 */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Current.requireAdmin("仅管理员可管理评论");
        Map<String, Object> p = Queries.params(request);
        p.put("scope", Scope.all());
        return PageResult.of(p, () -> commentMapper.count(p), page -> commentMapper.page(p));
    }

    public Comment get(Long id) {
        Comment c = id == null ? null : commentMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("评论不存在");
        }
        return c;
    }
}
