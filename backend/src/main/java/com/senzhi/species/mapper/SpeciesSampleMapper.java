package com.senzhi.species.mapper;

import com.senzhi.species.entity.SpeciesSample;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface SpeciesSampleMapper {

    int insert(SpeciesSample sample);

    int update(SpeciesSample sample);

    SpeciesSample selectById(@Param("id") Long id);

    SpeciesSample selectByAttachment(@Param("attachmentId") Long attachmentId);

    List<SpeciesSample> selectByObservation(@Param("observationId") Long observationId);

    int logicDelete(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    int countObservationLinks(@Param("id") Long id);

    /** 按物种与介质统计样本数（样本 ID 去重） */
    List<Map<String, Object>> statsBySpecies(@Param("ids") List<Long> ids);
}
