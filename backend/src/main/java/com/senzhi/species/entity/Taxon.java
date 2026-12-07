package com.senzhi.species.entity;

import lombok.Data;

import java.util.Date;

/** 生物分类节点：界—门—纲—目—科—属—种，叶节点通过 speciesId 关联真实物种 */
@Data
public class Taxon {

    private Long id;
    private Long parentId;
    private String name;
    private String scientificName;
    private String taxonRank;
    private String source;
    private Integer sort;
    private Long speciesId;
    private Date createdAt;
    private Integer isDeleted;
}
