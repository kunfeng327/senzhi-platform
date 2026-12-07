package com.senzhi.task.entity;

import lombok.Data;

/** 计划点位：走查点、无人机起降点或样线 */
@Data
public class TaskPoint {

    private Long id;
    private Long taskId;
    /** VISIT 走查点 / TAKEOFF 起降点 / LINE 样线 */
    private String pointType;
    private String name;
    private Integer seq;
    private Double longitude;
    private Double latitude;
    /** LINE 样线坐标串 JSON：[[lng,lat]…] */
    private String lineCoords;
    private Integer mustArrive;
    /** 到达半径（米） */
    private Integer arriveRadius;
    private Integer minPhotos;
    private Integer minAudios;
    private String note;

    /** 关联查询字段：打卡次数与其中到达成功的次数 */
    private Long visitCount;
    private Long arrivedCount;
}
