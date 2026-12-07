package com.senzhi.community.mapper;

import com.senzhi.community.entity.Comment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface CommentMapper {

    int insert(Comment comment);

    Comment selectById(@Param("id") Long id);

    /** 帖子详情页的评论列表：仅已发布且未删除、未隐藏 */
    List<Map<String, Object>> listVisible(@Param("postId") Long postId);

    long countVisible(@Param("postId") Long postId);

    List<Map<String, Object>> listVisiblePage(@Param("postId") Long postId,
                                              @Param("p") Map<String, Object> p);

    int logicDelete(@Param("id") Long id);

    int hide(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);
}
