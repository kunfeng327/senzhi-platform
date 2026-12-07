package com.senzhi.species.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 知识实体与知识关系（三元组）、收藏、修改建议 */
@Mapper
public interface KnowledgeMapper {

    int insertEntity(@Param("e") Map<String, Object> e);

    int updateEntity(@Param("e") Map<String, Object> e);

    Map<String, Object> selectEntity(@Param("id") Long id);

    List<Map<String, Object>> pageEntities(@Param("p") Map<String, Object> p);

    long countEntities(@Param("p") Map<String, Object> p);

    int countEntityRelations(@Param("id") Long id);

    int logicDeleteEntity(@Param("id") Long id);

    int insertRelation(@Param("r") Map<String, Object> r);

    int updateRelation(@Param("r") Map<String, Object> r);

    Map<String, Object> selectRelation(@Param("id") Long id);

    List<Map<String, Object>> pageRelations(@Param("p") Map<String, Object> p);

    long countRelations(@Param("p") Map<String, Object> p);

    int logicDeleteRelation(@Param("id") Long id);

    /** 物种的知识关系：带主体与客体名称 */
    List<Map<String, Object>> relationsOfSpecies(@Param("speciesId") Long speciesId);

    List<Map<String, Object>> publicObservations(@Param("speciesId") Long speciesId,
                                                 @Param("limit") int limit);

    long countPublicObservations(@Param("speciesId") Long speciesId);

    List<Map<String, Object>> relationsOfEntity(@Param("entityId") Long entityId);

    int insertFavorite(@Param("userId") Long userId, @Param("speciesId") Long speciesId);

    int deleteFavorite(@Param("userId") Long userId, @Param("speciesId") Long speciesId);

    int deleteFavorites(@Param("userId") Long userId, @Param("speciesIds") List<Long> speciesIds);

    int insertChange(@Param("c") Map<String, Object> c);

    List<Map<String, Object>> pageChanges(@Param("p") Map<String, Object> p);

    long countChanges(@Param("p") Map<String, Object> p);

    Map<String, Object> selectChange(@Param("id") Long id);

    int updateChangeStatus(@Param("id") Long id, @Param("status") String status,
                           @Param("opinion") String opinion, @Param("reviewerId") Long reviewerId);
}
