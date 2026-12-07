package com.senzhi.community.entity;

import lombok.Data;

import java.util.Date;

/** 举报：登录用户对帖子或评论的举报，由管理员处理 */
@Data
public class Report {

    private Long id;
    private String targetType;
    private Long targetId;
    private Long reporterId;
    private String reason;
    private String status;
    private String handleOpinion;
    private Long handlerId;
    private Date handledAt;
    private Date createdAt;
}
