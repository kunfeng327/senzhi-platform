package com.senzhi.area.entity;

import lombok.Data;
import java.util.Date;

/** 单位：调查队、研究中心等组织，成员与项目、作业区都归属到单位 */
@Data
public class Organization {
    private Long id;
    private String name;
    private String intro;
    private String status;
    private Date createdAt;
    private Integer isDeleted;
}
