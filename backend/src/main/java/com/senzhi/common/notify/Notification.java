package com.senzhi.common.notify;

import lombok.Data;

import java.util.Date;

/** 站内通知：专家分派、补充材料提醒、答复发布、审核退回等均生成通知 */
@Data
public class Notification {

    private Long id;
    private Long receiverId;
    private Long senderId;
    private String bizType;
    private Long bizId;
    private String content;
    private Integer isRead;
    private Date createdAt;
    private Integer isDeleted;
}
