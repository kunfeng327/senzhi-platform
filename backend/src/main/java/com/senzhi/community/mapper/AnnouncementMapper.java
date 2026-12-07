package com.senzhi.community.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface AnnouncementMapper {

    int insert(@Param("a") Map<String, Object> a);

    int update(@Param("a") Map<String, Object> a);

    int logicDelete(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);
}
