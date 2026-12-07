package com.senzhi.species.mapper;

import com.senzhi.species.entity.Taxon;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface TaxonMapper {

    int insert(Taxon taxon);

    int update(Taxon taxon);

    Taxon selectById(@Param("id") Long id);

    List<Taxon> selectAll();

    int countChildren(@Param("id") Long id);

    int logicDelete(@Param("id") Long id);

    /** 各分类节点下的有效物种数（按物种 ID 计数） */
    List<Map<String, Object>> countSpeciesByTaxon();
}
