package com.senzhi.expert.entity;

import lombok.Data;

import java.util.Date;

/** 专家答复（REPLY）、专家请求（REQUEST）与用户补充（SUPPLEMENT）的时间线记录 */
@Data
public class ExpertReply {

    private Long id;
    private Long questionId;
    private Long authorId;
    private String replyType;
    private String content;
    private Date createdAt;
}
