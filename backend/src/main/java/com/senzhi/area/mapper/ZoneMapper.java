package com.senzhi.area.mapper;

import com.senzhi.area.entity.AreaZone;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 作业分区 */
@Mapper
public interface ZoneMapper {

    int insert(AreaZone zone);

    int update(AreaZone zone);

    AreaZone selectById(@Param("id") Long id);

    /** 某作业区下的分区（含停用），带负责人姓名与任务数 */
    List<Map<String, Object>> listByArea(@Param("areaId") Long areaId);

    int logicDelete(@Param("id") Long id);

    /** 关联到该分区的调查任务数 */
    long countTasks(@Param("id") Long id);

    /** 用户在本单位仍担任负责人的分区数量 */
    long countManagingInOrg(@Param("orgId") Long orgId, @Param("userId") Long userId);

    /** 删除作业区时一并逻辑删除其分区 */
    int logicDeleteByArea(@Param("areaId") Long areaId);
}
