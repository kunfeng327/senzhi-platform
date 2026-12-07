package com.senzhi.community.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 内容审核记录：帖子的审核、提交、删除以及评论隐藏都写入 content_review */
@Mapper
public interface ContentReviewMapper {

    int insert(@Param("r") Map<String, Object> r);

    List<Map<String, Object>> listByTarget(@Param("targetType") String targetType,
                                           @Param("targetId") Long targetId);
}
