package com.senzhi.expert.mapper;

import com.senzhi.expert.entity.ChatMessage;
import com.senzhi.expert.entity.AnswerReference;
import com.senzhi.expert.entity.ChatSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 智能问答：会话、消息、引用 */
@Mapper
public interface ChatMapper {

    List<Map<String, Object>> sessionPage(@Param("p") Map<String, Object> p);

    long sessionCount(@Param("p") Map<String, Object> p);

    ChatSession selectSession(@Param("id") Long id);

    int insertSession(ChatSession session);

    int logicDeleteSession(@Param("id") Long id, @Param("userId") Long userId);

    int insertMessage(ChatMessage message);

    List<Map<String, Object>> messagesOf(@Param("sessionId") Long sessionId);

    Map<String, Object> selectMessage(@Param("id") Long id);

    /** 某批助手消息的引用条目 */
    List<Map<String, Object>> referencesOf(@Param("messageIds") List<Long> messageIds);

    int insertReference(@Param("r") AnswerReference r);
}
