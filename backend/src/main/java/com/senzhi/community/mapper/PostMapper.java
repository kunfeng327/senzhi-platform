package com.senzhi.community.mapper;

import com.senzhi.community.entity.Post;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface PostMapper {

    int insert(Post post);

    /** 草稿、退回、下架的帖子直接修改，同时丢弃遗留的待审核版本 */
    int updateDirect(Post post);

    /** 已公开帖子的修改写入待审核版本，公开内容保持不变 */
    int savePending(@Param("p") Post post);

    /** 审核通过：用待审核版本替换公开版本 */
    int applyPending(@Param("id") Long id, @Param("publishedAt") java.util.Date publishedAt);

    /** 审核驳回：丢弃待审核版本 */
    int discardPending(@Param("id") Long id, @Param("opinion") String opinion);

    /** 状态流转（提交、退回、下架），写入审核意见 */
    int updateStatus(@Param("id") Long id, @Param("status") String status,
                     @Param("opinion") String opinion);

    Post selectById(@Param("id") Long id);

    Map<String, Object> selectRow(@Param("id") Long id);

    int logicDelete(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    /** 待审核帖子：新提交待审，或已公开但存在待审核修改 */
    List<Map<String, Object>> pendingPage(@Param("p") Map<String, Object> p);

    long countPending(@Param("p") Map<String, Object> p);

    long countAll();

    int deleteRelations(@Param("bizType") String bizType, @Param("bizId") Long bizId);

    List<Long> likedIds(@Param("userId") Long userId, @Param("ids") List<Long> ids);

    /** 依赖 post_like(post_id, user_id) 唯一约束，重复点赞不生效 */
    int insertLikeIgnore(@Param("postId") Long postId, @Param("userId") Long userId);

    int deleteLike(@Param("postId") Long postId, @Param("userId") Long userId);

    long countLikes(@Param("postId") Long postId);
}
