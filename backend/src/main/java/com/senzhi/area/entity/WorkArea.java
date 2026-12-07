package com.senzhi.area.entity;

import lombok.Data;
import java.util.Date;

/** 作业区（测区）：带版本化边界的空间范围，任务必须挂在作业区或其分区下 */
@Data
public class WorkArea {
    private Long id;
    private String areaNo;
    private Long orgId;
    private String name;
    private String habitat;
    private String keySpecies;
    private String region;
    private Double centerLng;
    private Double centerLat;
    private String boundaryType;
    private String boundary;
    private Integer boundaryVersion;
    private String status;
    private Long managerId;
    private String description;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;
}
