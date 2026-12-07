package com.senzhi.identify.mapper;

import com.senzhi.identify.entity.Verification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface VerificationMapper {

    int insert(Verification verification);

    /** 某目标的复核历史，关联专家姓名与结论物种 */
    List<Map<String, Object>> listByTarget(@Param("targetType") String targetType,
                                           @Param("targetId") Long targetId);

    /** 待复核队列：待复核的观察记录与识别任务的并集 */
    List<Map<String, Object>> queue(@Param("p") Map<String, Object> p);

    long countQueue(@Param("p") Map<String, Object> p);

    /** 拥有 EXPERT 角色的有效账号 */
    List<Long> expertUserIds();
}
