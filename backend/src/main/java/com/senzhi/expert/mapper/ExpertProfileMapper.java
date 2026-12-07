package com.senzhi.expert.mapper;

import com.senzhi.expert.entity.ExpertProfile;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 专家申请与认证 */
@Mapper
public interface ExpertProfileMapper {

    ExpertProfile selectByUserId(@Param("userId") Long userId);

    ExpertProfile selectById(@Param("id") Long id);

    int insert(ExpertProfile profile);

    /** 退回后重新提交：复用同一份资料并回到待审核 */
    int reapply(@Param("p") ExpertProfile profile);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    int updateReview(@Param("id") Long id, @Param("status") String status,
                     @Param("opinion") String opinion, @Param("reviewerId") Long reviewerId);

    /** 物理删除待审核申请：user_id 唯一，保留已删记录会导致无法重新申请 */
    int deletePending(@Param("id") Long id);

    int insertReview(@Param("targetId") Long targetId, @Param("reviewerId") Long reviewerId,
                     @Param("action") String action, @Param("opinion") String opinion);

    List<Map<String, Object>> directions();
}
