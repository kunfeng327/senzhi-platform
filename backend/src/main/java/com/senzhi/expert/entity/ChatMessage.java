package com.senzhi.expert.entity;

import lombok.Data;

import java.util.Date;

/** 会话消息：role 为 USER/ASSISTANT，助手消息的 answer_mode 记录生成方式 */
@Data
public class ChatMessage {

    private Long id;
    private Long sessionId;
    private String role;
    private String content;
    /** RULE_MATCH/SPECIES_MATCH/NO_MATCH */
    private String answerMode;
    private Date createdAt;
}
