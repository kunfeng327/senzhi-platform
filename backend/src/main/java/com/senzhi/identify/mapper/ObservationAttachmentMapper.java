package com.senzhi.identify.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface ObservationAttachmentMapper {

    int insert(@Param("observationId") Long observationId, @Param("sampleId") Long sampleId);

    int countLink(@Param("observationId") Long observationId, @Param("sampleId") Long sampleId);

    /** 仅解除关联，样本本身保留 */
    int deleteLink(@Param("observationId") Long observationId, @Param("sampleId") Long sampleId);

    int deleteByObservation(@Param("observationId") Long observationId);

    /** 观察记录的样本列表（样本关联附件） */
    List<Map<String, Object>> selectSamples(@Param("observationId") Long observationId);
}
