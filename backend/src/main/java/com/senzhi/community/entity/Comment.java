package com.senzhi.community.entity;

import lombok.Data;

import java.util.Date;

/** 帖子评论：本人删除为逻辑删除，管理员删除为隐藏（HIDDEN）并保留审核记录 */
@Data
public class Comment {

    private Long id;
    private Long postId;
    private Long userId;
    private String content;
    private String status;
    private Date createdAt;
    private Integer isDeleted;
}
