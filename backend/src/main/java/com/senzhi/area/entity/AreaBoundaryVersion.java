package com.senzhi.area.entity;

import lombok.Data;
import java.util.Date;

/** 边界版本：作业区与分区每次边界变更追加一条，不覆盖历史 */
@Data
public class AreaBoundaryVersion {
    private Long id;
    private String areaType;
    private Long areaRefId;
    private Integer version;
    private String boundary;
    private Long changedBy;
    private String remark;
    private Date createdAt;
}
