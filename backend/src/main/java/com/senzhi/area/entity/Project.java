package com.senzhi.area.entity;

import lombok.Data;
import java.util.Date;

/** 调查项目：隶属单位，成员来自本单位 */
@Data
public class Project {
    private Long id;
    private String projectNo;
    private Long orgId;
    private String name;
    private Long leaderId;
    private String description;
    private String startDate;
    private String endDate;
    private String status;
    private Date createdAt;
    private Integer isDeleted;
}
