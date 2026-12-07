package com.senzhi.area.mapper;

import com.senzhi.area.entity.AreaBoundaryVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 边界版本历史 */
@Mapper
public interface BoundaryVersionMapper {

    int insert(AreaBoundaryVersion version);

    /** 版本历史，新的在前，带修改人姓名 */
    List<Map<String, Object>> listByRef(@Param("areaType") String areaType, @Param("refId") Long refId);

    /** 指定版本的边界，用于按历史版本还原 */
    String boundaryOfVersion(@Param("areaType") String areaType, @Param("refId") Long refId,
                             @Param("version") Integer version);
}
