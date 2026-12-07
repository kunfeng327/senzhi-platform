package com.senzhi.species.mapper;

import com.senzhi.species.entity.Species;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface SpeciesMapper {

    int insert(Species species);

    int update(Species species);

    Species selectById(@Param("id") Long id);

    Species selectByNo(@Param("speciesNo") String speciesNo);

    List<Species> selectByIds(@Param("ids") List<Long> ids);

    int logicDelete(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> favoritesOf(@Param("p") Map<String, Object> p,
                                          @Param("userId") Long userId);

    long countFavorites(@Param("p") Map<String, Object> p, @Param("userId") Long userId);

    List<Long> favoriteIds(@Param("userId") Long userId, @Param("speciesIds") List<Long> speciesIds);

    int countReferences(@Param("id") Long id);

    /** 推荐物种（首页） */
    List<Map<String, Object>> recommended(@Param("category") String category,
                                          @Param("limit") int limit);

    /** 有样本关联的物种及介质数量，无样本的物种由服务层补 0 */
    List<Map<String, Object>> sampleStats(@Param("ids") List<Long> ids);
}
