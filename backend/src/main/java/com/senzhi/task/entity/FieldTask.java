package com.senzhi.task.entity;

import lombok.Data;

import java.util.Date;
import java.util.List;

/** 调查任务：字段与 field_task 表一一对应，另带详情页需要的关联名称与核验进度 */
@Data
public class FieldTask {

    private Long id;
    private String taskNo;
    private Long projectId;
    private Long areaId;
    private Long zoneId;
    /** GROUND 地面走查 / DRONE 无人机巡查 */
    private String execType;
    private Long targetSpeciesId;
    /** 任务名称（计划目标） */
    private String goal;
    private String priority;
    private Date startTime;
    private Date endTime;
    private Long leaderId;
    private Long executorId;
    /** WHOLE 整个作业区 / ZONE 作业分区 / POLYGON 自绘多边形 */
    private String execScope;
    private String taskBoundary;
    /** 作业要求 */
    private String materialRequirement;
    private String status;
    /** 当前计划版本，0 表示尚未生成快照 */
    private Integer planVersion;
    private String cancelReason;
    private String rejectReason;
    private Long createdBy;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;

    // ---- 关联查询字段（仅详情使用） ----
    private Long orgId;
    private String areaName;
    private String zoneName;
    private String projectName;
    private String leaderName;
    private String executorName;
    private String creatorName;
    /** 已完成到达核验的点位数 */
    private Long arrivedPoints;
    /** 有坐标、可核验的计划点位数 */
    private Long plannedPoints;
    private List<TaskPoint> points;
}
