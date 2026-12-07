package com.senzhi.area.entity;

import lombok.Data;
import java.util.Date;

/** 作业分区：须完全位于父作业区内 */
@Data
public class AreaZone {
    private Long id;
    private String zoneNo;
    private Long areaId;
    private String name;
    private String boundaryType;
    private String boundary;
    private Integer boundaryVersion;
    private Long managerId;
    private String status;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;
}
