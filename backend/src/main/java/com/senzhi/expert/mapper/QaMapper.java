package com.senzhi.expert.mapper;

import com.senzhi.expert.entity.QaTopic;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 问答样例与匹配所需的物种、知识实体 */
@Mapper
public interface QaMapper {

    List<QaTopic> topics();

    /** 已发布物种的名称，用于物种匹配与引用名称回填 */
    List<Map<String, Object>> speciesNames(@Param("ids") List<Long> ids);

    Map<String, Object> selectEntity(@Param("id") Long id);
}
