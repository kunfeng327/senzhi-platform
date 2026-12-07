package com.senzhi.area.mapper;

import com.senzhi.area.entity.Organization;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

/** 单位与单位成员 */
@Mapper
public interface OrgMapper {

    int insert(Organization org);

    int update(Organization org);

    /** 含已逻辑删除的记录，用于校验名称唯一（organization.name 为唯一键） */
    Organization selectByName(@Param("name") String name);

    Organization selectById(@Param("id") Long id);

    List<Map<String, Object>> page(@Param("p") Map<String, Object> p);

    long count(@Param("p") Map<String, Object> p);

    List<Map<String, Object>> selectOptions(@Param("p") Map<String, Object> p);

    /** 成员、项目、作业区数量，用于删除前判断 */
    Map<String, Object> usage(@Param("id") Long id);

    int logicDelete(@Param("id") Long id);

    // ---------------- 成员 ----------------

    List<Map<String, Object>> members(@Param("orgId") Long orgId, @Param("status") String status);

    /** 全部有效用户下拉（带单位名），供系统管理员为任意单位选择负责人 */
    List<Map<String, Object>> selectUserOptions();

    /** 单位有效成员下拉（id、姓名、职责） */
    List<Map<String, Object>> memberOptions(@Param("orgId") Long orgId);

    Map<String, Object> selectMember(@Param("orgId") Long orgId, @Param("userId") Long userId);

    int insertMember(@Param("orgId") Long orgId, @Param("userId") Long userId, @Param("duty") String duty);

    int updateMember(@Param("id") Long id, @Param("duty") String duty, @Param("status") String status);

    /** 该用户是否可作为本单位的负责人或项目成员：本单位成员，或系统管理员 */
    long countValidMember(@Param("orgId") Long orgId, @Param("userId") Long userId);

    /** UserMapper 没有置空单位的方法：仅在用户仍属于该单位时清空 user.org_id */
    int clearUserOrg(@Param("userId") Long userId, @Param("orgId") Long orgId);
}
