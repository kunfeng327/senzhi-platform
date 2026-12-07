package com.senzhi.species.entity;

import lombok.Data;

import java.util.Date;

/** 物种档案：目录、介绍与图谱查询共用同一 species_no */
@Data
public class Species {

    private Long id;
    private String speciesNo;
    private Long taxonId;
    private String category;
    private String name;
    private String scientificName;
    private String habitat;
    private String features;
    private String description;
    private String protectionLevel;
    private String protectionSource;
    private String source;
    private String status;
    private Long maintainerId;
    private Long imageAttachmentId;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;
}
