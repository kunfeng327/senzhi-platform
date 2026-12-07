package com.senzhi.common.notify;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface NotificationMapper {

    int insert(Notification notification);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p, @Param("userId") Long userId);

    long count(@Param("p") Map<String, Object> p, @Param("userId") Long userId);

    long countUnread(@Param("userId") Long userId);

    int markRead(@Param("id") Long id, @Param("userId") Long userId);

    int markAllRead(@Param("userId") Long userId);

    int logicDelete(@Param("id") Long id, @Param("userId") Long userId);
}
