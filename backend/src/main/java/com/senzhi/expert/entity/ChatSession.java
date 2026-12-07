package com.senzhi.expert.entity;

import lombok.Data;

import java.util.Date;

/** 智能问答会话：一个用户可有多个会话，会话内的消息按时间排列 */
@Data
public class ChatSession {

    private Long id;
    private Long userId;
    private String title;
    private Date createdAt;
    private Integer isDeleted;
}
