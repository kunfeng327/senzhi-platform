package com.senzhi.expert.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import com.senzhi.expert.entity.AnswerReference;
import com.senzhi.expert.entity.ChatMessage;
import com.senzhi.expert.entity.ChatSession;
import com.senzhi.expert.entity.QaTopic;
import com.senzhi.expert.mapper.ChatMapper;
import com.senzhi.expert.mapper.QaMapper;
import com.senzhi.species.entity.Species;
import com.senzhi.species.mapper.SpeciesMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 知道智能问答（模拟模式）。
 * 问答采用关键词匹配与模板生成：先匹配物种名称，再按问答样例的关键词匹配，
 * 所有回答均标注为模拟结果，引用只写入数据库中真实存在的物种与知识实体。
 */
@Service
public class ChatService {

    public static final String MODE_SPECIES = "SPECIES_MATCH";
    public static final String MODE_RULE = "RULE_MATCH";
    public static final String MODE_NONE = "NO_MATCH";

    /** 所有回答统一附带的说明：模拟模式，不是检索结论 */
    static final String SIMULATED_NOTE = "（模拟模式 · 关键词匹配生成：以上内容由平台知识库模板组织，不是检索结论，请以图鉴与专家意见为准。）";

    static final String NO_MATCH_ANSWER = "抱歉，暂未在平台知识库中找到与这个问题匹配的内容。"
            + "目前可以回答四类问题：物种认识（形态特征、生境、保护等级）、影像采集（拍照与录音要求、识图格式）、"
            + "观察记录（提交要求、待鉴定、专家复核、定位失败处理）、平台操作（注册登录、专家申请、任务流程）。"
            + "你可以换一种问法，或选择：① 前往图鉴检索相关物种；② 向专家提问，由认证专家人工解答。";

    private final ChatMapper chatMapper;
    private final QaMapper qaMapper;
    private final SpeciesMapper speciesMapper;

    public ChatService(ChatMapper chatMapper, QaMapper qaMapper, SpeciesMapper speciesMapper) {
        this.chatMapper = chatMapper;
        this.qaMapper = qaMapper;
        this.speciesMapper = speciesMapper;
    }

    // ------------------------------------------------------------------
    // 会话
    // ------------------------------------------------------------------

    /** 本人会话列表，按最近提问时间倒序 */
    public PageResult<Map<String, Object>> pageSessions(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        p.put("userId", Current.require().getId());
        return PageResult.of(p, () -> chatMapper.sessionCount(p), page -> chatMapper.sessionPage(p));
    }

    @OpLog(value = "新建问答会话", bizType = "CHAT")
    public Map<String, Object> createSession(Map<String, Object> body) {
        LoginUser me = Current.require();
        String title = Queries.optional(Objects.toString(body.get("title"), ""), 128, "会话标题");
        ChatSession session = new ChatSession();
        session.setUserId(me.getId());
        session.setTitle(title == null ? "新对话" : title);
        session.setIsDeleted(0);
        chatMapper.insertSession(session);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", session.getId());
        out.put("title", session.getTitle());
        out.put("created_at", session.getCreatedAt());
        return out;
    }

    /** 只能删除本人会话，逻辑删除，消息保留 */
    @OpLog(value = "删除问答会话", bizType = "CHAT")
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(Long id) {
        if (chatMapper.logicDeleteSession(id, Current.require().getId()) == 0) {
            throw BizException.notFound("会话不存在或无权删除");
        }
    }

    @OpLog(value = "批量删除问答会话", bizType = "CHAT")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDeleteSessions(List<Long> ids) {
        Current.require();
        return BatchResult.run(ids, id -> {
            deleteSession(id);
            return null;
        });
    }

    /** 本人会话的消息列表，助手消息附带引用条目 */
    public List<Map<String, Object>> messages(Long sessionId) {
        requireOwnSession(sessionId);
        List<Map<String, Object>> messages = chatMapper.messagesOf(sessionId);
        List<Long> assistantIds = messages.stream()
                .filter(m -> "ASSISTANT".equals(m.get("role")))
                .map(m -> ((Number) m.get("id")).longValue())
                .toList();
        Map<Long, List<Map<String, Object>>> refs = new LinkedHashMap<>();
        if (!assistantIds.isEmpty()) {
            for (Map<String, Object> row : chatMapper.referencesOf(assistantIds)) {
                Long messageId = ((Number) row.get("message_id")).longValue();
                // 引用目标已被删除时不再展示，保证只指向真实条目
                if (row.get("exists_id") != null) {
                    refs.computeIfAbsent(messageId, k -> new ArrayList<>())
                            .add(reference(row.get("target_type"), row.get("target_id"),
                                    row.get("name"), row.get("note"), row.get("summary")));
                }
            }
        }
        for (Map<String, Object> m : messages) {
            List<Map<String, Object>> list = new ArrayList<>();
            if (MODE_NONE.equals(m.get("answer_mode"))) {
                list.addAll(noMatchLinks());
            } else if ("ASSISTANT".equals(m.get("role"))) {
                list.addAll(refs.getOrDefault(((Number) m.get("id")).longValue(), List.of()));
            }
            m.put("references", list);
            m.put("simulated", "ASSISTANT".equals(m.get("role")));
        }
        return messages;
    }

    /** 本人会话中的单条消息：转专家提问时用于带入原问题 */
    public Map<String, Object> message(Long messageId) {
        Map<String, Object> m = chatMapper.selectMessage(messageId);
        if (m == null || !Current.require().getId().equals(m.get("session_user_id"))) {
            throw BizException.notFound("问答消息不存在或无权查看");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", m.get("id"));
        out.put("sessionId", m.get("session_id"));
        out.put("role", m.get("role"));
        out.put("content", m.get("content"));
        out.put("answerMode", m.get("answer_mode"));
        out.put("createdAt", m.get("created_at"));
        return out;
    }

    // ------------------------------------------------------------------
    // 提问
    // ------------------------------------------------------------------

    /**
     * 提问流程：保存用户消息 → 匹配（物种名称优先，其次问答样例关键词）→
     * 保存助手消息并写入引用 → 返回回答。
     */
    @OpLog(value = "智能问答提问", bizType = "CHAT")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> ask(Map<String, Object> body) {
        LoginUser me = Current.require();
        String content = Queries.require(Objects.toString(body.get("content"), ""), "问题内容");
        if (content.length() > 1000) {
            throw BizException.badRequest("问题内容不能超过1000个字符");
        }
        Long sessionId = Queries.longOf(Objects.toString(body.get("sessionId"), ""), "会话");
        if (sessionId != null) {
            requireOwnSession(sessionId);
        } else {
            // 未指定会话时自动创建，标题取问题前 20 字
            ChatSession session = new ChatSession();
            session.setUserId(me.getId());
            session.setTitle(content.length() > 20 ? content.substring(0, 20) : content);
            session.setIsDeleted(0);
            chatMapper.insertSession(session);
            sessionId = session.getId();
        }

        ChatMessage userMsg = new ChatMessage();
        userMsg.setSessionId(sessionId);
        userMsg.setRole("USER");
        userMsg.setContent(content);
        chatMapper.insertMessage(userMsg);

        Matched matched = match(content);

        ChatMessage assistantMsg = new ChatMessage();
        assistantMsg.setSessionId(sessionId);
        assistantMsg.setRole("ASSISTANT");
        assistantMsg.setContent(matched.answer());
        assistantMsg.setAnswerMode(matched.mode());
        chatMapper.insertMessage(assistantMsg);

        List<Map<String, Object>> references = new ArrayList<>();
        if (matched.speciesId() != null) {
            Species s = speciesMapper.selectById(matched.speciesId());
            AnswerReference r = new AnswerReference();
            r.setMessageId(assistantMsg.getId());
            r.setTargetType("SPECIES");
            r.setTargetId(s.getId());
            r.setNote("物种档案：形态特征、生境与保护等级");
            chatMapper.insertReference(r);
            references.add(reference("SPECIES", s.getId(), s.getName(), r.getNote(), null));
        }
        if (matched.entityId() != null) {
            Map<String, Object> entity = qaMapper.selectEntity(matched.entityId());
            if (entity != null) {
                AnswerReference r = new AnswerReference();
                r.setMessageId(assistantMsg.getId());
                r.setTargetType("ENTITY");
                r.setTargetId(matched.entityId());
                r.setNote("知识条目：" + entity.get("name"));
                chatMapper.insertReference(r);
                references.add(reference("ENTITY", matched.entityId(),
                        entity.get("name"), r.getNote(), entity.get("summary")));
            }
        }
        if (MODE_NONE.equals(matched.mode())) {
            references.addAll(noMatchLinks());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("session_id", sessionId);
        out.put("message_id", assistantMsg.getId());
        out.put("answer", matched.answer());
        out.put("mode", matched.mode());
        out.put("simulated", true);
        out.put("references", references);
        return out;
    }

    /** 匹配结果：mode 为 SPECIES_MATCH / RULE_MATCH / NO_MATCH，引用目标 id 可为空 */
    private record Matched(String mode, String answer, Long speciesId, Long entityId) {
    }

    /**
     * 匹配规则：物种中文名或学名出现在问题中即为 SPECIES_MATCH（多个命中取名称最长的）；
     * 否则逐个比较问答样例的逗号分隔关键词，命中取关键词最长的一条为 RULE_MATCH；都不中为 NO_MATCH。
     */
    private Matched match(String content) {
        String text = content.toLowerCase(Locale.ROOT);
        Long speciesId = null;
        String speciesName = null;
        String scientific = null;
        for (Map<String, Object> row : qaMapper.speciesNames(null)) {
            String name = Objects.toString(row.get("name"), "");
            String sci = Objects.toString(row.get("scientific_name"), "");
            if (!name.isBlank() && (text.contains(name.toLowerCase(Locale.ROOT))
                    || (!sci.isBlank() && text.contains(sci.toLowerCase(Locale.ROOT))))) {
                speciesId = ((Number) row.get("id")).longValue();
                speciesName = name;
                scientific = sci;
                break;
            }
        }
        if (speciesId != null) {
            Species s = speciesMapper.selectById(speciesId);
            return new Matched(MODE_SPECIES, speciesAnswer(s, speciesName, scientific), speciesId, null);
        }

        QaTopic best = null;
        int bestLen = 0;
        for (QaTopic topic : qaMapper.topics()) {
            for (String keyword : topic.getKeywords().split(",")) {
                String kw = keyword.trim().toLowerCase(Locale.ROOT);
                if (!kw.isEmpty() && text.contains(kw) && kw.length() > bestLen) {
                    best = topic;
                    bestLen = kw.length();
                }
            }
        }
        if (best == null) {
            return new Matched(MODE_NONE, NO_MATCH_ANSWER + SIMULATED_NOTE, null, null);
        }
        // 引用只保留数据库中真实存在的物种与知识实体
        Long refSpecies = null;
        if (best.getSpeciesId() != null && !qaMapper.speciesNames(List.of(best.getSpeciesId())).isEmpty()) {
            refSpecies = best.getSpeciesId();
        }
        Long refEntity = best.getEntityId() != null && qaMapper.selectEntity(best.getEntityId()) != null
                ? best.getEntityId() : null;
        return new Matched(MODE_RULE, best.getAnswer() + SIMULATED_NOTE, refSpecies, refEntity);
    }

    /** 用物种档案信息组织回答，不编造档案以外的内容 */
    private String speciesAnswer(Species s, String matchedName, String scientific) {
        StringBuilder sb = new StringBuilder("根据图鉴档案，")
                .append(s.getName()).append("（").append(s.getScientificName()).append("，")
                .append("PLANT".equals(s.getCategory()) ? "植物" : "动物").append("）");
        if (!Objects.equals(matchedName, s.getName()) && matchedName.equalsIgnoreCase(scientific)) {
            sb.append("，你提到的“").append(matchedName).append("”是它的学名");
        }
        sb.append("。");
        if (s.getFeatures() != null && !s.getFeatures().isBlank()) {
            sb.append("主要特征：").append(s.getFeatures().trim());
            if (!sb.substring(sb.length() - 1).matches("[。！？!?]")) {
                sb.append("。");
            }
        }
        if (s.getHabitat() != null && !s.getHabitat().isBlank()) {
            sb.append("常见生境：").append(s.getHabitat().trim()).append("。");
        }
        if (s.getProtectionLevel() != null && !s.getProtectionLevel().isBlank()) {
            sb.append("保护等级：").append(s.getProtectionLevel().trim());
            if (s.getProtectionSource() != null && !s.getProtectionSource().isBlank()) {
                sb.append("（来源：").append(s.getProtectionSource().trim()).append("）");
            }
            sb.append("。");
        }
        if (s.getDescription() != null && !s.getDescription().isBlank()) {
            String desc = s.getDescription().trim();
            sb.append("补充说明：").append(desc.length() > 120 ? desc.substring(0, 120) + "……" : desc).append("。");
        }
        sb.append("可在图鉴中查看该物种的完整资料、样本与观察记录。").append(SIMULATED_NOTE);
        return sb.toString();
    }

    /** 未命中时的两个入口，只作为页面跳转信息返回，不写 answer_reference */
    static List<Map<String, Object>> noMatchLinks() {
        List<Map<String, Object>> links = new ArrayList<>();
        links.add(reference("LINK_SPECIES", null, "图鉴检索", "/pages/species/index", "按名称或学名检索物种档案"));
        links.add(reference("LINK_EXPERT", null, "向专家提问", "/pages/expert/index", "由认证专家人工解答"));
        return links;
    }

    private static Map<String, Object> reference(Object type, Object id, Object name,
                                                 Object note, Object summary) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("targetType", type);
        item.put("targetId", id == null ? null : ((Number) id).longValue());
        item.put("name", name);
        item.put("note", note);
        item.put("summary", summary);
        return item;
    }

    private void requireOwnSession(Long sessionId) {
        ChatSession session = chatMapper.selectSession(sessionId);
        if (session == null || !session.getUserId().equals(Current.require().getId())) {
            throw BizException.notFound("会话不存在或无权查看");
        }
    }
}
