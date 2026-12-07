package com.senzhi.identify.mapper;

import com.senzhi.identify.entity.IdentifyTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;
import java.util.Map;

@Mapper
public interface IdentifyTaskMapper {

    int insert(IdentifyTask task);

    IdentifyTask selectById(@Param("id") Long id);

    /** 更新任务状态；FAILED 时写入失败原因，结束时写入完成时间 */
    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("errorMsg") String errorMsg, @Param("finishTime") Date finishTime);

    int updateReview(@Param("id") Long id, @Param("reviewStatus") String reviewStatus,
                     @Param("reviewRequest") String reviewRequest);

    /** 仅当处于待复核状态时更新，避免两位专家重复复核 */
    int updateReviewIfRequested(@Param("id") Long id, @Param("reviewStatus") String reviewStatus);

    int logicDelete(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    /** 已发布物种，作为模拟识别的候选池；orderIds 非空时只取这些目的下级物种 */
    List<Map<String, Object>> candidateSpecies(@Param("category") String category,
                                               @Param("orderIds") List<Long> orderIds);

    List<Long> orderIdsByName(@Param("name") String name);
}
