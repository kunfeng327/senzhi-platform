package com.senzhi.identify.entity;

import lombok.Data;

import java.util.Date;

/** 识图 / 知音任务：mode 为调用模式，review_status 为专家复核状态 */
@Data
public class IdentifyTask {

    private Long id;
    private String taskNo;
    private Long userId;
    private String taskType;
    private Long attachmentId;
    private String mode;
    private String status;
    private Date requestTime;
    private Date finishTime;
    private String errorMsg;
    private String reviewStatus;
    private String reviewRequest;
    private Integer isDeleted;
}
