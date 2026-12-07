package com.senzhi.common.web;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 门户首页聚合查询：只读取已公开发布的数据 */
@Mapper
public interface HomeMapper {

    /** 首页统计：物种、样本、观察记录、注册用户、社区分享 */
    Map<String, Object> stats();

    /** 推荐物种：按收藏数排序 */
    List<Map<String, Object>> recommendedSpecies(@Param("limit") int limit);

    /** 最新已发布帖子 */
    List<Map<String, Object>> latestPosts(@Param("limit") int limit);

    /** 最新公告 */
    List<Map<String, Object>> announcements(@Param("limit") int limit);

    /** 已公开且有答复的专家问答 */
    List<Map<String, Object>> publicQuestions(@Param("limit") int limit);

    /** 最新已审核通过且对外公开的观察记录，只取行政区，不取经纬度 */
    List<Map<String, Object>> publicObservations(@Param("limit") int limit);
}
