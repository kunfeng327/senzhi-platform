package com.senzhi.expert.entity;

import lombok.Data;

import java.util.Date;

/** 专家申请与认证：一个用户只有一份资料，状态 PENDING/APPROVED/REJECTED */
@Data
public class ExpertProfile {

    private Long id;
    private Long userId;
    private String direction;
    private String bio;
    private Long proofAttachmentId;
    private String status;
    private String reviewOpinion;
    private Long reviewerId;
    private Date reviewedAt;
    private Date createdAt;
    private Integer isDeleted;
}
