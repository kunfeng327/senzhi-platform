package com.senzhi.community.mapper;

import com.senzhi.community.entity.Report;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface ReportMapper {

    int insert(Report report);

    Report selectById(@Param("id") Long id);

    int markHandled(@Param("p") Map<String, Object> p);

    /** 同一用户对同一内容只能有一条未处理的举报 */
    long countPendingOf(@Param("reporterId") Long reporterId, @Param("targetType") String targetType,
                        @Param("targetId") Long targetId);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    /** report 表没有 is_deleted 列，只能物理删除，且仅限已处理的举报 */
    int deleteHandled(@Param("id") Long id);
}
