package com.senzhi.expert.service;

import com.senzhi.auth.mapper.UserMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.FileService;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import com.senzhi.expert.entity.ExpertQuestion;
import com.senzhi.expert.entity.ExpertReply;
import com.senzhi.expert.mapper.ExpertProfileMapper;
import com.senzhi.expert.mapper.ExpertQuestionMapper;
import com.senzhi.species.mapper.SpeciesMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 专家问答：提问、分派、接收、答复、补充材料、确认与公开。
 * 状态流转：WAIT_ASSIGN → WAIT_ACCEPT → PROCESSING ⇄ WAIT_SUPPLEMENT → ANSWERED → CLOSED，
 * 专家拒收后回到 WAIT_ASSIGN。所有流转都带“原状态”条件更新，防止并发下重复操作。
 */
@Service
public class ExpertQuestionService {

    private static final Set<String> STATUSES = Set.of(
            "WAIT_ASSIGN", "WAIT_ACCEPT", "PROCESSING", "WAIT_SUPPLEMENT", "ANSWERED", "CLOSED");
    /** 公开问答只展示已答复或已关闭的问题 */
    private static final List<String> PUBLIC_STATUSES = List.of("ANSWERED", "CLOSED");
    private static final int MAX_ATTACHMENTS = 9;

    private final ExpertQuestionMapper questionMapper;
    private final ExpertProfileMapper profileMapper;
    private final UserMapper userMapper;
    private final SpeciesMapper speciesMapper;
    private final FileService fileService;
    private final NotificationService notificationService;

    public ExpertQuestionService(ExpertQuestionMapper questionMapper, ExpertProfileMapper profileMapper,
                                 UserMapper userMapper, SpeciesMapper speciesMapper,
                                 FileService fileService, NotificationService notificationService) {
        this.questionMapper = questionMapper;
        this.profileMapper = profileMapper;
        this.userMapper = userMapper;
        this.speciesMapper = speciesMapper;
        this.fileService = fileService;
        this.notificationService = notificationService;
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /**
     * 问题列表。public=1 时游客可看公开问答；scope=pending / all 仅管理员；
     * scope=expert 为受理专家的工作台列表（分派给当前登录用户的问题）；其余情况只返回本人的提问。
     */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        String scope = Objects.toString(p.remove("scope"), "");
        if ("1".equals(Objects.toString(p.remove("public"), ""))) {
            p.remove("status");
            p.put("publicOnly", 1);
            p.put("statuses", PUBLIC_STATUSES);
            return query(p);
        }
        LoginUser me = Current.require();
        switch (scope) {
            case "pending" -> {
                Current.requireAdmin("仅管理员可查看待分配问题");
                p.put("status", "WAIT_ASSIGN");
            }
            case "all" -> Current.requireAdmin("仅管理员可查看全部问题");
            case "expert" -> {
                // 工作台列表：专家看分派给自己的问题；管理员被分派问题时同样可以处理
                Current.check(me.isExpert() || me.isAdmin(), "仅认证专家可查看受理的问题");
                p.put("expertId", me.getId());
            }
            default -> p.put("userId", me.getId());
        }
        return query(p);
    }

    private PageResult<Map<String, Object>> query(Map<String, Object> p) {
        Object status = p.get("status");
        if (status != null && !STATUSES.contains(status)) {
            throw BizException.badRequest("问题状态参数无效");
        }
        return PageResult.of(p, () -> questionMapper.count(p), page -> questionMapper.page(p));
    }

    /**
     * 问题详情：已公开且已答复/关闭的问题任何人可看；
     * 未公开的问题只对提问人、受理专家和管理员可见。
     */
    public Map<String, Object> detail(Long id) {
        Map<String, Object> q = requireQuestion(id);
        LoginUser me = Current.get();
        boolean isAsker = me != null && me.getId().equals(num(q.get("user_id")));
        boolean isExpert = me != null && q.get("expert_id") != null
                && me.getId().equals(num(q.get("expert_id")));
        boolean admin = me != null && me.isAdmin();
        boolean open = Objects.toString(q.get("is_public"), "0").equals("1")
                && PUBLIC_STATUSES.contains(q.get("status"));
        if (!open && !isAsker && !isExpert && !admin) {
            throw BizException.notFound("问题不存在或无权查看");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", num(q.get("id")));
        out.put("questionNo", q.get("question_no"));
        out.put("title", q.get("title"));
        out.put("background", q.get("background"));
        out.put("direction", q.get("direction"));
        out.put("status", q.get("status"));
        out.put("isPublic", q.get("is_public"));
        out.put("createdAt", q.get("created_at"));
        out.put("updatedAt", q.get("updated_at"));
        out.put("userId", q.get("user_id"));
        out.put("userName", q.get("user_name"));
        out.put("expertId", q.get("expert_id"));
        out.put("expertName", q.get("expert_name"));
        out.put("speciesId", q.get("species_id"));
        out.put("speciesName", q.get("species_name"));
        out.put("observationId", q.get("observation_id"));
        out.put("chatMessageId", q.get("chat_message_id"));
        out.put("attachments", fileService.relations("QUESTION", id));

        Map<String, Object> chatMessage = null;
        if (q.get("chat_message_id") != null) {
            Map<String, Object> m = questionMapper.selectChatMessage(num(q.get("chat_message_id")));
            if (m != null) {
                chatMessage = new LinkedHashMap<>();
                chatMessage.put("id", m.get("id"));
                chatMessage.put("content", m.get("content"));
                chatMessage.put("answerMode", m.get("answer_mode"));
                chatMessage.put("createdAt", m.get("created_at"));
            }
        }
        out.put("chatMessage", chatMessage);

        List<Map<String, Object>> replies = new ArrayList<>();
        for (Map<String, Object> r : questionMapper.repliesOf(id)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", num(r.get("id")));
            item.put("replyType", r.get("reply_type"));
            item.put("content", r.get("content"));
            item.put("createdAt", r.get("created_at"));
            item.put("authorId", num(r.get("author_id")));
            item.put("authorName", r.get("author_name"));
            item.put("authorIsExpert", r.get("author_is_expert"));
            // 用户补充的材料附件挂在补充记录上，只随详情返回给有权查看的人
            item.put("attachments", "SUPPLEMENT".equals(r.get("reply_type"))
                    ? fileService.relations("REPLY", num(r.get("id"))) : List.of());
            replies.add(item);
        }
        out.put("replies", replies);

        String status = Objects.toString(q.get("status"), "");
        Map<String, Object> can = new LinkedHashMap<>();
        can.put("assign", admin && "WAIT_ASSIGN".equals(status));
        can.put("accept", isExpert && "WAIT_ACCEPT".equals(status));
        can.put("reject", isExpert && "WAIT_ACCEPT".equals(status));
        can.put("requestSupplement", isExpert && "PROCESSING".equals(status));
        can.put("reply", isExpert && "PROCESSING".equals(status));
        can.put("supplement", isAsker && "WAIT_SUPPLEMENT".equals(status));
        can.put("confirm", isAsker && "ANSWERED".equals(status));
        can.put("togglePublic", isAsker && PUBLIC_STATUSES.contains(status));
        can.put("edit", isAsker && "WAIT_ASSIGN".equals(status));
        can.put("delete", admin || (isAsker && ("WAIT_ASSIGN".equals(status) || "CLOSED".equals(status))));
        out.put("can", can);
        return out;
    }

    // ------------------------------------------------------------------
    // 提问人操作
    // ------------------------------------------------------------------

    @OpLog(value = "向专家提问", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Map<String, Object> body) {
        LoginUser me = Current.require();
        ExpertQuestion q = new ExpertQuestion();
        q.setUserId(me.getId());
        fillContent(q, body);
        q.setQuestionNo(Nos.next("QT"));
        q.setStatus("WAIT_ASSIGN");
        q.setIsPublic(flag(body.get("isPublic"), "是否公开"));
        q.setIsDeleted(0);

        // 从智能问答转专家：只能带入本人会话中的消息
        Long chatMessageId = longOf(body.get("chatMessageId"), "原问答消息");
        if (chatMessageId != null) {
            Map<String, Object> m = questionMapper.selectChatMessage(chatMessageId);
            if (m == null || !me.getId().equals(num(m.get("session_user_id")))) {
                throw BizException.badRequest("关联的问答消息不存在或不属于本人");
            }
            q.setChatMessageId(chatMessageId);
        }
        questionMapper.insert(q);
        fileService.relate("QUESTION", q.getId(), attachmentIds(body.get("attachmentIds")));
        return Map.of("id", q.getId(), "questionNo", q.getQuestionNo());
    }

    /** 仅待分配的问题可由提问人修改内容 */
    @OpLog(value = "修改专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        Map<String, Object> row = requireQuestion(id);
        requireAsker(row, "仅提问人可修改问题");
        requireStatus(row, "WAIT_ASSIGN", "问题已进入处理流程，不能修改");
        ExpertQuestion q = new ExpertQuestion();
        q.setId(id);
        fillContent(q, body);
        questionMapper.updateContent(q);
    }

    /** 提问人可删除待分配或已关闭的问题，管理员可删除全部问题 */
    @OpLog(value = "删除专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> row = requireQuestion(id);
        if (me.getId().equals(num(row.get("user_id")))) {
            String status = Objects.toString(row.get("status"), "");
            if (!"WAIT_ASSIGN".equals(status) && !"CLOSED".equals(status)) {
                throw BizException.conflict("处理中的问题不能删除，可等待答复后关闭");
            }
        } else {
            Current.requireAdmin("仅提问人或管理员可删除问题");
        }
        questionMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDelete(List<Long> ids) {
        Current.require();
        return BatchResult.run(ids, id -> {
            delete(id);
            return null;
        });
    }

    /** 提问人补充材料：待补充 → 处理中 */
    @OpLog(value = "补充问题材料", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void supplement(Long id, Map<String, Object> body) {
        Map<String, Object> q = requireQuestion(id);
        requireAsker(q, "仅提问人可补充材料");
        requireStatus(q, "WAIT_SUPPLEMENT", "当前不需要补充材料");
        String content = Queries.require(text(body.get("content")), "补充说明");
        limit(content, 2000, "补充说明");
        ExpertReply reply = addReply(id, Current.require().getId(), "SUPPLEMENT", content);
        fileService.relate("REPLY", reply.getId(), attachmentIds(body.get("attachmentIds")));
        transition(id, "WAIT_SUPPLEMENT", "PROCESSING");
        sendNotice(q.get("expert_id"), "SUPPLEMENT", id, "你受理的问题「" + q.get("title") + "」已收到提问人补充的材料，请继续处理。");
    }

    /** 提问人确认已解决：已答复 → 已关闭 */
    @OpLog(value = "确认问题已解决", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void confirm(Long id) {
        Map<String, Object> q = requireQuestion(id);
        requireAsker(q, "仅提问人可确认问题已解决");
        requireStatus(q, "ANSWERED", "专家尚未答复，不能确认解决");
        transition(id, "ANSWERED", "CLOSED");
        sendNotice(q.get("expert_id"), "EXPERT_CLOSED", id, "提问人已确认问题「" + q.get("title") + "」解决。");
    }

    /** 提问人选择是否公开，仅已答复或已关闭的问题可公开 */
    @OpLog(value = "设置问题公开状态", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void togglePublic(Long id, Map<String, Object> body) {
        Map<String, Object> q = requireQuestion(id);
        requireAsker(q, "仅提问人可设置是否公开");
        if (!PUBLIC_STATUSES.contains(q.get("status"))) {
            throw BizException.conflict("仅已答复或已关闭的问题可以公开");
        }
        questionMapper.updatePublic(id, flag(body.get("isPublic"), "是否公开"));
    }

    // ------------------------------------------------------------------
    // 管理员与专家操作
    // ------------------------------------------------------------------

    /** 管理员分派：被分派人必须具有 EXPERT 角色 */
    @OpLog(value = "分派专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void assign(Long id, Map<String, Object> body) {
        LoginUser me = Current.requireAdmin("仅管理员可分派问题");
        Map<String, Object> q = requireQuestion(id);
        requireStatus(q, "WAIT_ASSIGN", "该问题已被分派或已处理");
        Long expertId = longOf(body.get("expertId"), "专家");
        if (expertId == null) {
            throw BizException.badRequest("请选择受理专家");
        }
        if (!userMapper.selectRoleCodes(expertId).contains(LoginUser.EXPERT)) {
            throw BizException.badRequest("所选用户不是认证专家，不能分派");
        }
        String direction = null;
        var profile = profileMapper.selectByUserId(expertId);
        if (profile != null) {
            direction = profile.getDirection();
        }
        if (questionMapper.assign(id, expertId, direction) == 0) {
            throw BizException.conflict("该问题已被分派，请刷新后重试");
        }
        notificationService.send(expertId, me.getId(), "EXPERT_ASSIGN", id,
                "管理员向你分派了问题「" + q.get("title") + "」，请在专家工作台接收或拒收。");
    }

    /** 受理专家接收：待接收 → 处理中 */
    @OpLog(value = "接收专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void accept(Long id) {
        Map<String, Object> q = requireQuestion(id);
        requireAssignedExpert(q, "仅受理专家可接收该问题");
        requireStatus(q, "WAIT_ACCEPT", "问题不在待接收状态");
        transition(id, "WAIT_ACCEPT", "PROCESSING");
        sendNotice(q.get("user_id"), "ACCEPT", id, "专家已接收你的问题「" + q.get("title") + "」，正在处理。");
    }

    /** 受理专家拒收：记录拒收原因，回到待分配，并通知提问人与管理员 */
    @OpLog(value = "拒收专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void reject(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> q = requireQuestion(id);
        requireAssignedExpert(q, "仅受理专家可拒收该问题");
        requireStatus(q, "WAIT_ACCEPT", "问题不在待接收状态");
        String reason = Queries.require(text(body.get("reason")), "拒收原因");
        limit(reason, 500, "拒收原因");
        addReply(id, me.getId(), "REQUEST", "专家拒收：" + reason);
        if (questionMapper.rejectBack(id) == 0) {
            throw BizException.conflict("问题状态已变化，请刷新后重试");
        }
        String notice = "专家拒收了问题「" + q.get("title") + "」，问题已回到待分配。原因：" + reason;
        sendNotice(q.get("user_id"), "EXPERT_ASSIGN", id, notice);
        for (Long adminId : questionMapper.selectAdminIds()) {
            sendNotice(adminId, "EXPERT_ASSIGN", id, notice);
        }
    }

    /** 受理专家要求补充材料：处理中 → 待补充 */
    @OpLog(value = "要求补充材料", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void requestSupplement(Long id, Map<String, Object> body) {
        Map<String, Object> q = requireQuestion(id);
        requireAssignedExpert(q, "仅受理专家可要求补充材料");
        requireStatus(q, "PROCESSING", "问题不在处理中状态");
        String content = Queries.require(text(body.get("content")), "补充要求");
        limit(content, 1000, "补充要求");
        addReply(id, Current.require().getId(), "REQUEST", content);
        transition(id, "PROCESSING", "WAIT_SUPPLEMENT");
        sendNotice(q.get("user_id"), "SUPPLEMENT", id,
                "专家请你对问题「" + q.get("title") + "」补充材料：" + content);
    }

    /** 受理专家答复：处理中 → 已答复 */
    @OpLog(value = "答复专家问题", bizType = "EXPERT_QUESTION")
    @Transactional(rollbackFor = Exception.class)
    public void reply(Long id, Map<String, Object> body) {
        Map<String, Object> q = requireQuestion(id);
        requireAssignedExpert(q, "仅受理专家可答复该问题");
        requireStatus(q, "PROCESSING", "问题不在处理中状态");
        String content = Queries.require(text(body.get("content")), "答复内容");
        limit(content, 5000, "答复内容");
        addReply(id, Current.require().getId(), "REPLY", content);
        transition(id, "PROCESSING", "ANSWERED");
        sendNotice(q.get("user_id"), "REPLY", id, "你的问题「" + q.get("title") + "」已得到专家答复。");
    }

    // ------------------------------------------------------------------
    // 内部方法
    // ------------------------------------------------------------------

    private void fillContent(ExpertQuestion q, Map<String, Object> body) {
        q.setTitle(Queries.require(text(body.get("title")), "问题标题"));
        limit(q.getTitle(), 128, "问题标题");
        q.setBackground(Queries.optional(text(body.get("background")), 5000, "问题背景"));
        q.setDirection(Queries.optional(text(body.get("direction")), 64, "专业方向"));
        q.setSpeciesId(longOf(body.get("speciesId"), "关联物种"));
        if (q.getSpeciesId() != null && speciesMapper.selectById(q.getSpeciesId()) == null) {
            throw BizException.badRequest("关联的物种不存在");
        }
        q.setObservationId(longOf(body.get("observationId"), "关联观察记录"));
    }

    private ExpertReply addReply(Long questionId, Long authorId, String type, String content) {
        ExpertReply reply = new ExpertReply();
        reply.setQuestionId(questionId);
        reply.setAuthorId(authorId);
        reply.setReplyType(type);
        reply.setContent(content);
        questionMapper.insertReply(reply);
        return reply;
    }

    /** 带原状态条件的流转，返回 0 说明状态已被他人改变 */
    private void transition(Long id, String from, String to) {
        if (questionMapper.updateStatus(id, from, to) == 0) {
            throw BizException.conflict("问题状态已变化，请刷新后重试");
        }
    }

    private void sendNotice(Object receiverId, String bizType, Long questionId, String content) {
        notificationService.send(num(receiverId), Current.require().getId(), bizType, questionId, content);
    }

    private Map<String, Object> requireQuestion(Long id) {
        Map<String, Object> q = questionMapper.selectById(id);
        if (q == null) {
            throw BizException.notFound("问题不存在");
        }
        return q;
    }

    private void requireAsker(Map<String, Object> q, String message) {
        Current.check(Current.require().getId().equals(num(q.get("user_id"))), message);
    }

    private void requireAssignedExpert(Map<String, Object> q, String message) {
        LoginUser me = Current.require();
        Current.check(me.getId().equals(num(q.get("expert_id"))), message);
    }

    private static void requireStatus(Map<String, Object> q, String expected, String message) {
        if (!expected.equals(q.get("status"))) {
            throw BizException.conflict(message);
        }
    }

    private List<Long> attachmentIds(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list) || list.size() > MAX_ATTACHMENTS) {
            throw BizException.badRequest("附件最多上传" + MAX_ATTACHMENTS + "个");
        }
        List<Long> ids = new ArrayList<>();
        for (Object item : list) {
            Long attId = longOf(item, "附件");
            if (attId == null) {
                continue;
            }
            requireOwnAttachment(attId);
            ids.add(attId);
        }
        return ids;
    }

    /** 附件必须是已上传的真实文件，且只能关联本人上传的文件（管理员除外） */
    private void requireOwnAttachment(Long attId) {
        LoginUser me = Current.require();
        var att = fileService.get(attId);
        if (!me.getId().equals(att.getUploaderId()) && !me.isAdmin()) {
            throw BizException.forbidden("只能关联本人上传的文件");
        }
    }

    private static int flag(Object raw, String field) {
        if (raw == null || "".equals(raw)) {
            return 0;
        }
        String value = String.valueOf(raw);
        if ("1".equals(value) || "true".equals(value)) {
            return 1;
        }
        if ("0".equals(value) || "false".equals(value)) {
            return 0;
        }
        throw BizException.badRequest(field + "参数无效");
    }

    private static Long longOf(Object raw, String field) {
        if (raw == null || "".equals(raw)) {
            return null;
        }
        return Queries.longOf(String.valueOf(raw), field);
    }

    private static Long num(Object raw) {
        return raw == null ? null : ((Number) raw).longValue();
    }

    private static String text(Object raw) {
        return raw == null ? "" : String.valueOf(raw);
    }

    private static void limit(String value, int max, String field) {
        if (value.length() > max) {
            throw BizException.badRequest(field + "不能超过" + max + "个字符");
        }
    }
}
