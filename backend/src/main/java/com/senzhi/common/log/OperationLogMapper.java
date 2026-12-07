package com.senzhi.common.log;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface OperationLogMapper {

    int insert(OperationLog log);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    OperationLog selectById(@Param("id") Long id);

    /** 删除表示归档：移出默认视图，保留审计依据 */
    int archive(@Param("id") Long id, @Param("operatorId") Long operatorId);

    List<Map<String, Object>> recent(@Param("bizType") String bizType,
                                     @Param("targetId") Long targetId,
                                     @Param("limit") int limit);
}
