package com.senzhi.expert.entity;

import lombok.Data;

/** 问答引用：只能指向数据库中真实存在的物种或知识实体 */
@Data
public class AnswerReference {

    private Long id;
    private Long messageId;
    /** SPECIES/ENTITY */
    private String targetType;
    private Long targetId;
    private String note;
}
