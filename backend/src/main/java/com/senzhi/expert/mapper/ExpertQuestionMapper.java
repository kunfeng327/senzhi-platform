package com.senzhi.expert.mapper;

import com.senzhi.expert.entity.ExpertQuestion;
import com.senzhi.expert.entity.ExpertReply;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 专家问题与答复时间线 */
@Mapper
public interface ExpertQuestionMapper {

    int insert(ExpertQuestion question);

    Map<String, Object> selectById(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    int updateContent(@Param("q") ExpertQuestion question);

    int logicDelete(@Param("id") Long id);

    /** 按状态流转条件更新，返回 0 表示状态已被他人改变 */
    int updateStatus(@Param("id") Long id, @Param("from") String from, @Param("to") String to);

    int assign(@Param("id") Long id, @Param("expertId") Long expertId, @Param("direction") String direction);

    int rejectBack(@Param("id") Long id);

    int updatePublic(@Param("id") Long id, @Param("isPublic") Integer isPublic);

    List<Map<String, Object>> repliesOf(@Param("questionId") Long questionId);

    int insertReply(ExpertReply reply);

    Map<String, Object> selectChatMessage(@Param("id") Long id);

    List<Long> selectAdminIds();
}
