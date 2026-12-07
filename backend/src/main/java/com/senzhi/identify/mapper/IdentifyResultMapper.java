package com.senzhi.identify.mapper;

import com.senzhi.identify.entity.IdentifyResult;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface IdentifyResultMapper {

    int insert(IdentifyResult result);

    IdentifyResult selectById(@Param("id") Long id);

    /** 任务的全部候选结果，关联图鉴名称与编号 */
    List<Map<String, Object>> selectByTask(@Param("taskId") Long taskId);
}
