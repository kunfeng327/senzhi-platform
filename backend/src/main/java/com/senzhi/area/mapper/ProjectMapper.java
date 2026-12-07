package com.senzhi.area.mapper;

import com.senzhi.area.entity.Project;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 调查项目与项目成员 */
@Mapper
public interface ProjectMapper {

    int insert(Project project);

    int update(Project project);

    Project selectById(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> selectOptions(@Param("p") Map<String, Object> p);

    int logicDelete(@Param("id") Long id);

    int deleteMembers(@Param("projectId") Long projectId);

    int insertMember(@Param("projectId") Long projectId, @Param("userId") Long userId);

    List<Map<String, Object>> members(@Param("projectId") Long projectId);

    /** 项目下的调查任务数（field_task 由任务模块维护，这里只做计数） */
    long countTasks(@Param("projectId") Long projectId);

    /** 用户在本单位仍担任负责人的项目数 */
    long countLeadingInOrg(@Param("orgId") Long orgId, @Param("userId") Long userId);

    /** 成员被移出单位时，同时清理其在本单位项目中的成员关系 */
    int deleteMemberOfOrg(@Param("orgId") Long orgId, @Param("userId") Long userId);
}
