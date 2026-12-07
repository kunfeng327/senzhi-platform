package com.senzhi.community.entity;

import lombok.Data;

import java.util.Date;

/**
 * 社区帖子。状态流转：DRAFT → PENDING → PUBLISHED / REJECTED / OFFLINE。
 * 已公开的帖子被作者修改时不直接替换公开版本，新内容先写入 pending_title / pending_content，
 * 由 has_pending 标记，待管理员审核通过后再替换。
 */
@Data
public class Post {

    private Long id;
    private Long authorId;
    private String category;
    private String title;
    private String content;
    private String status;
    private Long observationId;
    private String pendingContent;
    private String pendingTitle;
    private Integer hasPending;
    private String reviewOpinion;
    private Date publishedAt;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;
}
