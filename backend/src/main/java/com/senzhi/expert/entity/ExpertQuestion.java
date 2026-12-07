package com.senzhi.expert.entity;

import lombok.Data;

import java.util.Date;

/** 专家问题：WAIT_ASSIGN → WAIT_ACCEPT → PROCESSING ⇄ WAIT_SUPPLEMENT → ANSWERED → CLOSED */
@Data
public class ExpertQuestion {

    private Long id;
    private String questionNo;
    private Long userId;
    private Long expertId;
    private String direction;
    private String title;
    private String background;
    private Long speciesId;
    private Long observationId;
    private String status;
    private Integer isPublic;
    private Long chatMessageId;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;
}
