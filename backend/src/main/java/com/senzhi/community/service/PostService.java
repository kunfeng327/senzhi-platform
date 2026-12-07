package com.senzhi.community.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.FileService;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import com.senzhi.community.entity.Post;
import com.senzhi.community.mapper.CommentMapper;
import com.senzhi.community.mapper.ContentReviewMapper;
import com.senzhi.community.mapper.PostMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 社区分享：帖子发布、修改、提交审核、删除与详情。
 * 帖子状态：DRAFT（草稿）→ PENDING（待审核）→ PUBLISHED（已发布）/ REJECTED（退回修改）/ OFFLINE（已下架）。
 * 已公开的帖子被作者修改时不直接替换公开版本，而是写入待审核版本，审核通过后再替换。
 */
@Service
public class PostService {

    /** 分类：观察笔记、科普分享、求鉴定 */
    public static final Set<String> CATEGORIES = Set.of("NOTE", "SCIENCE", "ID_HELP");

    /** 分类与状态的中文名称，供 JSP 页面输出 */
    public static final Map<String, String> CATEGORY_NAMES =
            Map.of("NOTE", "观察笔记", "SCIENCE", "科普分享", "ID_HELP", "求鉴定");
    public static final Map<String, String> STATUS_NAMES = Map.of(
            "DRAFT", "草稿", "PENDING", "待审核", "PUBLISHED", "已发布",
            "REJECTED", "退回修改", "OFFLINE", "已下架");

    /** 帖子最多关联的图片数 */
    private static final int MAX_IMAGES = 9;

    private final PostMapper postMapper;
    private final CommentMapper commentMapper;
    private final ContentReviewMapper reviewMapper;
    private final FileService fileService;
    private final NotificationService notificationService;

    public PostService(PostMapper postMapper, CommentMapper commentMapper,
                       ContentReviewMapper reviewMapper, FileService fileService,
                       NotificationService notificationService) {
        this.postMapper = postMapper;
        this.commentMapper = commentMapper;
        this.reviewMapper = reviewMapper;
        this.fileService = fileService;
        this.notificationService = notificationService;
    }

    public static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    public static String categoryName(String category) {
        return switch (category == null ? "" : category) {
            case "NOTE" -> "观察笔记";
            case "SCIENCE" -> "科普分享";
            case "ID_HELP" -> "求鉴定";
            default -> String.valueOf(category);
        };
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /**
     * 帖子列表。游客只看到已发布；登录用户加 mine=1 查本人全部状态（数据范围限定为本人）；
     * 管理员可用 status 参数查询全部状态的帖子。
     */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        return pageOf(request, false);
    }

    PageResult<Map<String, Object>> pageOf(HttpServletRequest request, boolean forceMine) {
        LoginUser me = Current.get();
        Map<String, Object> p;
        boolean mine = forceMine || "1".equals(request.getParameter("mine"));
        if (me == null) {
            p = Queries.params(request);
            p.put("status", "PUBLISHED");
        } else if (mine) {
            return jspPage(request, me);
        } else {
            p = Queries.params(request);
            if (!me.isAdmin()) {
                // 非管理员只能看到已公开的帖子
                p.put("status", "PUBLISHED");
            } else if (p.get("status") == null) {
                p.put("status", "PUBLISHED");
            }
        }
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> postMapper.count(p), page -> postMapper.page(p));
        List<Map<String, Object>> rows = result.getList();
        fileService.decorate(rows, "image_stored", "cover_url");
        markLiked(rows, me);
        return result;
    }

    /** 当前用户的分享列表（含全部状态）：数据范围限定为本人，支持 kw、category、status 筛选 */
    public PageResult<Map<String, Object>> jspPage(HttpServletRequest request, LoginUser me) {
        Map<String, Object> p = Queries.scoped(request, me, "t.author_id", "t.author_id");
        // “我的分享”只返回本人的数据：单位管理者的范围在此收敛为本人
        Scope scope = (Scope) p.get("scope");
        if (!Scope.SELF.equals(scope.getType())) {
            p.put("scope", new Scope(Scope.SELF, me.getId(), null, "t.author_id", "t.author_id"));
        }
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> postMapper.count(p), page -> postMapper.page(p));
        fileService.decorate(result.getList(), "image_stored", "cover_url");
        markLiked(result.getList(), me);
        return result;
    }

    private void markLiked(List<Map<String, Object>> rows, LoginUser me) {
        if (me == null || rows.isEmpty()) {
            return;
        }
        List<Long> ids = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            ids.add(((Number) row.get("id")).longValue());
        }
        Set<Long> liked = new HashSet<>(postMapper.likedIds(me.getId(), ids));
        for (Map<String, Object> row : rows) {
            row.put("liked", liked.contains(((Number) row.get("id")).longValue()));
        }
    }

    /** 帖子详情：非已发布的帖子仅作者本人与管理员可见 */
    public Map<String, Object> detail(Long id) {
        Post post = get(id);
        LoginUser me = Current.get();
        boolean owner = me != null && me.getId().equals(post.getAuthorId());
        boolean admin = me != null && me.isAdmin();
        if (!"PUBLISHED".equals(post.getStatus()) && !owner && !admin) {
            // 帖子存在但未公开：对本人以外一律按不存在处理，避免泄露未审核内容
            throw BizException.notFound("帖子不存在或未公开");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", post.getId());
        out.put("title", post.getTitle());
        out.put("category", post.getCategory());
        out.put("categoryName", categoryName(post.getCategory()));
        out.put("content", post.getContent());
        out.put("status", post.getStatus());
        out.put("observationId", post.getObservationId());
        out.put("authorId", post.getAuthorId());
        out.put("authorName", postMapper.selectRow(id).get("author_name"));
        out.put("publishedAt", post.getPublishedAt());
        out.put("createdAt", post.getCreatedAt());
        out.put("updatedAt", post.getUpdatedAt());
        out.put("images", fileService.relations("POST", id));
        out.put("comments", commentMapper.listVisible(id));
        out.put("likeCount", postMapper.countLikes(id));
        out.put("liked", me != null && !postMapper.likedIds(me.getId(), List.of(id)).isEmpty());
        // 以下字段只对作者本人与管理员返回，游客看到的始终是已公开的版本
        boolean manage = owner || admin;
        out.put("reviewOpinion", manage ? post.getReviewOpinion() : null);
        out.put("hasPending", manage && post.getHasPending() != null && post.getHasPending() == 1);
        out.put("pendingTitle", manage ? post.getPendingTitle() : null);
        out.put("pendingContent", manage ? post.getPendingContent() : null);
        out.put("reviews", manage ? reviewMapper.listByTarget("POST", id) : List.of());
        boolean editable = owner && !"PENDING".equals(post.getStatus());
        out.put("canEdit", editable);
        out.put("canSubmit", owner && editable && !"PUBLISHED".equals(post.getStatus()));
        out.put("canDelete", owner && deleteReason(id) == null);
        return out;
    }

    public Post get(Long id) {
        Post post = id == null ? null : postMapper.selectById(id);
        if (post == null) {
            throw BizException.notFound("帖子不存在");
        }
        return post;
    }

    /** 评论、点赞、举报只能针对已公开的帖子 */
    public Post requirePublished(Long id) {
        Post post = get(id);
        if (!"PUBLISHED".equals(post.getStatus())) {
            throw BizException.badRequest("该帖子未公开，不能进行此操作");
        }
        return post;
    }

    // ------------------------------------------------------------------
    // 发布、修改、提交、删除
    // ------------------------------------------------------------------

    /** 发帖：asDraft=1 存为草稿，否则直接提交审核 */
    @OpLog(value = "发布分享", bizType = "POST")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        boolean draft = isDraftBody(body);
        Post post = new Post();
        post.setAuthorId(me.getId());
        String title = Queries.require(str(body.get("title")), "标题");
        if (title.length() > 128) {
            throw BizException.badRequest("标题不能超过128个字符");
        }
        post.setTitle(title);
        post.setCategory(checkCategory(str(body.get("category"))));
        post.setContent(Queries.require(str(body.get("content")), "正文"));
        if (post.getContent().length() > 20000) {
            throw BizException.badRequest("正文不能超过20000个字符");
        }
        post.setObservationId(Queries.longOf(str(body.get("observationId")), "关联观察记录"));
        post.setStatus(draft ? "DRAFT" : "PENDING");
        postMapper.insert(post);
        List<Long> ids = imageIds(body);
        fileService.relate("POST", post.getId(), ids);
        if (!draft) {
            record("POST", post.getId(), me.getId(), "SUBMIT", "提交审核");
        }
        return post.getId();
    }

    /** asDraft 为 true 或 "1" 时存为草稿 */
    public static boolean isDraftBody(Map<String, Object> body) {
        Object v = body.get("asDraft");
        return v instanceof Boolean b ? b : v != null && "1".equals(String.valueOf(v));
    }

    private String checkCategory(String category) {
        String c = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(c)) {
            throw BizException.badRequest("分类只能是观察笔记、科普分享或求鉴定");
        }
        return c;
    }

    /** 图片须为本人已上传的图片附件，最多 9 张 */
    private List<Long> imageIds(Map<String, Object> body) {
        Object raw = body.get("attachmentIds");
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list) || list.size() > MAX_IMAGES) {
            throw BizException.badRequest("图片不能超过" + MAX_IMAGES + "张");
        }
        List<Long> ids = new ArrayList<>();
        for (Object o : list) {
            if (o == null || String.valueOf(o).isBlank()) {
                continue;
            }
            Long id = Queries.longOf(String.valueOf(o), "图片");
            if (!"IMAGE".equals(fileService.get(id).getMediaType())) {
                throw BizException.badRequest("帖子只能关联图片文件");
            }
            if (!ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * 修改帖子：仅作者本人。已公开（PUBLISHED）的内容不直接替换，新标题正文写入待审核版本，
     * 帖子保持 PUBLISHED 并标记 has_pending=1；DRAFT/REJECTED/OFFLINE 可直接修改。
     */
    @OpLog(value = "修改分享", bizType = "POST")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Post post = get(id);
        requireAuthor(post, me);
        if ("PENDING".equals(post.getStatus())) {
            throw BizException.conflict("帖子正在审核中，请等待审核结果后再修改");
        }
        String title = body.get("title") == null ? post.getTitle()
                : Queries.require(str(body.get("title")), "标题");
        if (title.length() > 128) {
            throw BizException.badRequest("标题不能超过128个字符");
        }
        String content = body.get("content") == null ? post.getContent()
                : Queries.require(str(body.get("content")), "正文");
        if (content.length() > 20000) {
            throw BizException.badRequest("正文不能超过20000个字符");
        }
        Post data = new Post();
        data.setId(id);
        data.setTitle(title);
        data.setContent(content);
        data.setCategory(body.get("category") == null ? post.getCategory()
                : checkCategory(str(body.get("category"))));
        data.setObservationId(body.get("observationId") == null ? post.getObservationId()
                : Queries.longOf(str(body.get("observationId")), "关联观察记录"));
        if ("PUBLISHED".equals(post.getStatus())) {
            // 公开版本保持不变，等待管理员审核新版本
            postMapper.savePending(data);
        } else {
            postMapper.updateDirect(data);
        }
        // 传入了 attachmentIds（可为空数组）才替换图片
        if (body.containsKey("attachmentIds")) {
            List<Long> ids = imageIds(body);
            postMapper.deleteRelations("POST", id);
            fileService.relate("POST", id, ids);
        }
    }

    private void requireAuthor(Post post, LoginUser me) {
        if (!me.getId().equals(post.getAuthorId())) {
            throw BizException.forbidden("只能修改本人发布的分享");
        }
    }

    /** 提交审核：草稿、被退回或已下架的帖子补充资料后重新进入审核 */
    @OpLog(value = "提交分享审核", bizType = "POST")
    @Transactional(rollbackFor = Exception.class)
    public void submit(Long id) {
        LoginUser me = Current.require();
        Post post = get(id);
        requireAuthor(post, me);
        if (!List.of("DRAFT", "REJECTED", "OFFLINE").contains(post.getStatus())) {
            throw BizException.conflict("当前状态不能提交审核");
        }
        postMapper.updateStatus(id, "PENDING", null);
        record("POST", id, me.getId(), "SUBMIT", "提交审核");
    }

    /** 作者只能删除草稿、退回、下架的帖子；已发布的须先由管理员下架；管理员可删除全部 */
    public String deleteReason(Long id) {
        LoginUser me = Current.require();
        Post post = id == null ? null : postMapper.selectById(id);
        if (post == null) {
            return "帖子不存在";
        }
        if (me.isAdmin()) {
            return null;
        }
        if (!me.getId().equals(post.getAuthorId())) {
            return "只能删除本人发布的分享";
        }
        if ("PUBLISHED".equals(post.getStatus())) {
            return "已发布的分享需先由管理员下架后才能删除";
        }
        if ("PENDING".equals(post.getStatus())) {
            return "审核中的分享不能删除，请等待审核结果";
        }
        return null;
    }

    @OpLog(value = "删除分享", bizType = "POST")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        LoginUser me = Current.require();
        String reason = deleteReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        postMapper.logicDelete(id);
        record("POST", id, me.getId(), "DELETE",
                me.isAdmin() ? "管理员删除" : "作者删除");
    }

    @OpLog(value = "批量删除分享", bizType = "POST")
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

    // ------------------------------------------------------------------
    // 供审核、举报处理调用
    // ------------------------------------------------------------------

    /** 审核通过：有待审核修改时替换公开版本，否则把待审核帖子发布 */
    @Transactional(rollbackFor = Exception.class)
    public void publish(Post post, LoginUser reviewer) {
        if (post.getHasPending() != null && post.getHasPending() == 1) {
            postMapper.applyPending(post.getId(), new Date());
        } else {
            if (!"PENDING".equals(post.getStatus())) {
                throw BizException.conflict("该帖子不在待审核状态");
            }
            postMapper.updateStatus(post.getId(), "PUBLISHED", null);
        }
        notificationService.send(post.getAuthorId(), reviewer.getId(), "COMMUNITY_REVIEW",
                post.getId(), "您的分享「" + post.getTitle() + "」已审核通过并发布");
    }

    /** 退回：新帖子置为 REJECTED；已公开帖子的修改被驳回时保持 PUBLISHED，仅丢弃待审核版本 */
    @Transactional(rollbackFor = Exception.class)
    public void reject(Post post, LoginUser reviewer, String opinion) {
        boolean pendingEdit = post.getHasPending() != null && post.getHasPending() == 1;
        if ("PUBLISHED".equals(post.getStatus())) {
            if (!pendingEdit) {
                throw BizException.conflict("该帖子没有待审核的修改");
            }
            postMapper.discardPending(post.getId(), opinion);
            notificationService.send(post.getAuthorId(), reviewer.getId(), "COMMUNITY_REVIEW",
                    post.getId(), "您对分享「" + post.getTitle() + "」的修改未通过审核：" + opinion);
            return;
        }
        if (!"PENDING".equals(post.getStatus())) {
            if (!pendingEdit) {
                throw BizException.conflict("该帖子不在待审核状态");
            }
            // 帖子已下架或退回后遗留的待审核修改：只丢弃修改，状态不变
            postMapper.discardPending(post.getId(), opinion);
            return;
        }
        postMapper.updateStatus(post.getId(), "REJECTED", opinion);
        notificationService.send(post.getAuthorId(), reviewer.getId(), "COMMUNITY_REVIEW",
                post.getId(), "您的分享「" + post.getTitle() + "」被退回修改：" + opinion);
    }

    /** 下架：已公开的帖子改为 OFFLINE，前台不再展示 */
    @Transactional(rollbackFor = Exception.class)
    public void offline(Post post, LoginUser reviewer, String opinion) {
        if (!"PUBLISHED".equals(post.getStatus())) {
            throw BizException.conflict("只有已发布的分享才能下架");
        }
        postMapper.updateStatus(post.getId(), "OFFLINE", opinion);
        notificationService.send(post.getAuthorId(), reviewer.getId(), "COMMUNITY_REVIEW",
                post.getId(), "您的分享「" + post.getTitle() + "」已被下架：" + opinion);
    }

    /** 写内容审核记录：记录操作人、动作与原因 */
    public void record(String targetType, Long targetId, Long operatorId, String action, String opinion) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("targetType", targetType);
        r.put("targetId", targetId);
        r.put("reviewerId", operatorId);
        r.put("action", action);
        r.put("opinion", opinion == null ? null : opinion.substring(0, Math.min(500, opinion.length())));
        reviewMapper.insert(r);
    }
}
