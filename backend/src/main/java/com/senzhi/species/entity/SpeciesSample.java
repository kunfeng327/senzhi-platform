package com.senzhi.species.entity;

import lombok.Data;

import java.util.Date;

/** 物种样本：一份媒体内容对应一条样本，speciesId 为空表示待鉴定 */
@Data
public class SpeciesSample {

    private Long id;
    private String sampleNo;
    private Long attachmentId;
    private Long speciesId;
    private String mediaType;
    private Long observationId;
    private Long workAreaId;
    private Long orgId;
    private Long creatorId;
    private Date collectedAt;
    private String source;
    private String reviewStatus;
    private String description;
    private Date createdAt;
    private Integer isDeleted;
}
