package com.senzhi.identify.mapper;

import com.senzhi.identify.entity.Observation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface ObservationMapper {

    int insert(Observation observation);

    int update(Observation observation);

    Observation selectById(@Param("id") Long id);

    /** 记录及其关联的物种、作业区、任务名称 */
    Map<String, Object> selectRow(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    int logicDelete(@Param("id") Long id);

    /** 提交：更新业务状态，并清空上一轮复核状态与意见 */
    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("reviewStatus") String reviewStatus,
                     @Param("reviewComment") String reviewComment);

    /** 专家复核：reviewStatus 为结论；status 为空表示不改变业务状态 */
    int updateReview(@Param("id") Long id, @Param("reviewStatus") String reviewStatus,
                     @Param("status") String status, @Param("reviewComment") String reviewComment,
                     @Param("speciesId") Long speciesId);

    /** 仅当处于待复核状态时更新，用于并发复核时只生效一次 */
    int updateReviewIfRequested(@Param("id") Long id, @Param("reviewStatus") String reviewStatus,
                                @Param("status") String status,
                                @Param("reviewComment") String reviewComment,
                                @Param("speciesId") Long speciesId);

    /** 删除观察记录时，其来源样本一并逻辑删除 */
    int deleteSamplesOf(@Param("observationId") Long observationId);

    /** 公开列表：仅已通过复核且非私有的记录，不返回经纬度 */
    List<Map<String, Object>> publicPage(@Param("p") Map<String, Object> p);

    long publicCount(@Param("p") Map<String, Object> p);
}
