package com.senzhi.auth.mapper;

import com.senzhi.auth.entity.Role;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RoleMapper {

    List<Role> selectAll();

    Role selectByCode(@Param("code") String code);

    List<Role> selectByUserId(@Param("userId") Long userId);

    int grant(@Param("userId") Long userId, @Param("roleId") Long roleId,
              @Param("grantedBy") Long grantedBy);

    int revoke(@Param("userId") Long userId, @Param("roleId") Long roleId);

    int revokeAll(@Param("userId") Long userId);

    /** 拥有某角色的有效账号数 */
    int countActiveUsers(@Param("roleCode") String roleCode);
}
