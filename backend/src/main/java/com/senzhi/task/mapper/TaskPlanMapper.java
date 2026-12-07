package com.senzhi.task.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 任务计划快照：发布时锁定作业区/分区边界、点位与要求，之后作业区边界变更不影响已下发任务 */
@Mapper
public interface TaskPlanMapper {

    int insert(Map<String, Object> p);

    Integer maxVersion(@Param("taskId") Long taskId);

    /** 最新一版快照；没有快照时返回 null */
    Map<String, Object> latest(@Param("taskId") Long taskId);

    List<Map<String, Object>> list(@Param("taskId") Long taskId);
}
