package com.senzhi.common.file;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface AttachmentMapper {

    int insert(Attachment attachment);

    Attachment selectById(@Param("id") Long id);

    Attachment selectByStoredName(@Param("storedName") String storedName);

    List<Attachment> selectByIds(@Param("ids") List<Long> ids);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    int logicDelete(@Param("id") Long id);

    int countRelations(@Param("attachmentId") Long attachmentId);

    int insertRelation(@Param("bizType") String bizType, @Param("bizId") Long bizId,
                       @Param("attachmentId") Long attachmentId);

    List<Map<String, Object>> relations(@Param("bizType") String bizType,
                                        @Param("bizId") Long bizId);
}
