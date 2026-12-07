package com.senzhi.task.mapper;

import com.senzhi.task.entity.FieldTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 调查任务：任务主表、计划点位及作业区/分区/项目/人员的只读查询 */
@Mapper
public interface TaskMapper {

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    /** 任务详情（一对一关联名称，一对多带出计划点位） */
    FieldTask selectDetail(@Param("id") Long id);

    /** 单条任务的平铺字段，供服务层做权限与状态判断 */
    Map<String, Object> selectById(@Param("id") Long id);

    int insert(Map<String, Object> p);

    int update(Map<String, Object> p);

    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("planVersion") Integer planVersion);

    int updateRejectReason(@Param("id") Long id, @Param("reason") String reason);

    int updateCancelReason(@Param("id") Long id, @Param("reason") String reason);

    int updateExecutor(@Param("id") Long id, @Param("executorId") Long executorId);

    int logicDelete(@Param("id") Long id);

    // ---------------- 作业区、分区、项目、人员（M6 / M1 的数据，只读取不修改） ----------------

    Map<String, Object> selectArea(@Param("id") Long id);

    Map<String, Object> selectZone(@Param("id") Long id);

    Map<String, Object> selectProject(@Param("id") Long id);

    Map<String, Object> selectUser(@Param("id") Long id);

    /** 用户是否为某单位的有效成员（user.org_id 或 org_member） */
    int countOrgMember(@Param("orgId") Long orgId, @Param("userId") Long userId);

    int countSpecies(@Param("id") Long id);

    // ---------------- 计划点位 ----------------

    List<Map<String, Object>> listPoints(@Param("taskId") Long taskId);

    Map<String, Object> selectPoint(@Param("id") Long id);

    int maxSeq(@Param("taskId") Long taskId);

    int insertPoint(Map<String, Object> p);

    int updatePoint(Map<String, Object> p);

    int logicDeletePoint(@Param("id") Long id);

    // ---------------- 到达核验记录 ----------------

    List<Map<String, Object>> listVisits(@Param("taskId") Long taskId);

    Map<String, Object> selectVisit(@Param("id") Long id);

    Map<String, Object> selectRecentVisit(@Param("taskId") Long taskId, @Param("pointId") Long pointId,
                                          @Param("userId") Long userId, @Param("since") java.util.Date since);

    int countVisits(@Param("pointId") Long pointId);

    int insertVisit(Map<String, Object> p);

    /** 每个成员的打卡数、到达数与首末时间 */
    List<Map<String, Object>> visitStats(@Param("taskId") Long taskId);

    // ---------------- 成果验收记录 ----------------

    int insertAcceptance(Map<String, Object> p);

    List<Map<String, Object>> listAcceptances(@Param("taskId") Long taskId);
}
