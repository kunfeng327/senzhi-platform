package com.senzhi.auth.mapper;

import com.senzhi.auth.entity.Role;
import com.senzhi.auth.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

@Mapper
public interface UserMapper {

    int insert(User user);

    User selectById(@Param("id") Long id);

    User selectByUsername(@Param("username") String username);

    List<String> selectRoleCodes(@Param("userId") Long userId);

    int updateProfile(User user);

    int updatePassword(@Param("id") Long id, @Param("passwordHash") String passwordHash);

    int updateSecurity(@Param("id") Long id, @Param("question") String question,
                       @Param("answerHash") String answerHash);

    int updateStatus(@Param("id") Long id, @Param("status") String status);

    int updateOrg(@Param("id") Long id, @Param("orgId") Long orgId);

    int logicDelete(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    List<Long> selectOrgManagers(@Param("orgId") Long orgId);

    /** 有效账号数量（用于概览统计） */
    long countActive();

    List<Map<String, Object>> selectByIds(@Param("ids") List<Long> ids);
}
