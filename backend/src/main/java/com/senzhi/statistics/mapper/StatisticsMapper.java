package com.senzhi.statistics.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/**
 * 统计查询：全部为只读聚合 SQL，直接查各业务表，不依赖其他模块的 Mapper。
 * 参数 p 中的 orgId 为数据范围：null 表示全平台，否则限定本单位。
 */
@Mapper
public interface StatisticsMapper {

    // ---------------- 概览卡片 ----------------

    /** 物种按类别（动物/植物/其他）计数 */
    List<Map<String, Object>> speciesByCategory();

    /** 样本按媒体类型计数 */
    List<Map<String, Object>> sampleByMedia(@Param("p") Map<String, Object> p);

    /** 观察记录按状态计数 */
    List<Map<String, Object>> observationByStatus(@Param("p") Map<String, Object> p);

    /** 用户按角色计数（一个用户多个角色时在每个角色下各计一次） */
    List<Map<String, Object>> userByRole(@Param("p") Map<String, Object> p);

    /** 帖子按状态计数 */
    List<Map<String, Object>> postByStatus(@Param("p") Map<String, Object> p);

    /** 专家问题总数 */
    long countQuestions(@Param("p") Map<String, Object> p);

    /** 任务按状态计数 */
    List<Map<String, Object>> taskByStatus(@Param("p") Map<String, Object> p);

    /** 待专家复核数：观察记录、识别任务 */
    List<Map<String, Object>> pendingReview(@Param("p") Map<String, Object> p);

    /** 待审核帖子数：新投稿、公开后修改待重审 */
    List<Map<String, Object>> pendingAudit(@Param("p") Map<String, Object> p);

    // ---------------- 趋势与分布 ----------------

    /** 近 N 天每日新增（kind：observation/sample/post/task） */
    List<Map<String, Object>> dailyTrend(@Param("p") Map<String, Object> p);

    /** 观察记录最多的物种 */
    List<Map<String, Object>> speciesTop(@Param("p") Map<String, Object> p);

    /** 样本按物种类别计数（未鉴定单列） */
    List<Map<String, Object>> sampleByCategory(@Param("p") Map<String, Object> p);

    /** 观察记录按作业区分布，带作业区中心点 */
    List<Map<String, Object>> geoByArea(@Param("p") Map<String, Object> p);

    /** 观察记录按行政区分布，中心点取区内作业区中心的平均位置 */
    List<Map<String, Object>> geoByRegion(@Param("p") Map<String, Object> p);

    /** 未关联作业区的观察记录数 */
    long countGeoUnassigned(@Param("p") Map<String, Object> p);

    // ---------------- 明细列表（分页） ----------------

    List<Map<String, Object>> pageUsers(@Param("p") Map<String, Object> p);

    long countUsers(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> pageExperts(@Param("p") Map<String, Object> p);

    long countExperts(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> pageTasks(@Param("p") Map<String, Object> p);

    long countTasks(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> pageAreas(@Param("p") Map<String, Object> p);

    long countAreas(@Param("p") Map<String, Object> p);

    // ---------------- 导出明细 ----------------

    /** 观察记录明细，不含经纬度 */
    List<Map<String, Object>> exportObservations(@Param("p") Map<String, Object> p);

    /** 样本明细 */
    List<Map<String, Object>> exportSamples(@Param("p") Map<String, Object> p);

    /** 物种明细及观察、样本数 */
    List<Map<String, Object>> exportSpecies(@Param("p") Map<String, Object> p);
}
