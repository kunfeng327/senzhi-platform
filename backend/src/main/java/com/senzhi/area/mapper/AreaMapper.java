package com.senzhi.area.mapper;

import com.senzhi.area.entity.WorkArea;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 作业区（测区） */
@Mapper
public interface AreaMapper {

    int insert(WorkArea area);

    int update(WorkArea area);

    WorkArea selectById(@Param("id") Long id);

    /** 作业区所属单位名、负责人姓名（一对一关联用 JOIN 实现） */
    Map<String, Object> selectNames(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    /** 地图总览：可见作业区的边界与中心 */
    List<Map<String, Object>> selectForMap(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> selectOptions(@Param("p") Map<String, Object> p);

    int updateStatus(@Param("id") Long id, @Param("status") String status);

    int logicDelete(@Param("id") Long id);

    /** 关联的任务、观察记录、样本数量，用于删除前判断 */
    Map<String, Object> usage(@Param("id") Long id);

    /** 用户在本单位仍担任负责人的作业区数量 */
    long countManagingInOrg(@Param("orgId") Long orgId, @Param("userId") Long userId);
}
