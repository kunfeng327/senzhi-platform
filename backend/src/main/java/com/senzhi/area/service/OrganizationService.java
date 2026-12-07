package com.senzhi.area.service;

import com.senzhi.area.entity.Organization;
import com.senzhi.area.mapper.AreaMapper;
import com.senzhi.area.mapper.OrgMapper;
import com.senzhi.area.mapper.ProjectMapper;
import com.senzhi.area.mapper.ZoneMapper;
import com.senzhi.auth.entity.User;
import com.senzhi.auth.mapper.UserMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单位与单位成员。
 * 规则：
 *   - 单位本身的增删改只有系统管理员可做；单位管理者只看本单位。
 *   - 成员关系由系统管理员或本单位管理者维护；一个用户同一时间只能属于一个单位。
 *   - 单位下仍有成员、项目或作业区时不能删除。
 *   - 单位管理者的角色授权（ORG_MANAGER）在账号管理里完成，这里只管成员关系。
 */
@Service
public class OrganizationService {

    private static final String DENIED = "系统拒绝非授权操作";

    private final OrgMapper orgMapper;
    private final UserMapper userMapper;
    private final ProjectMapper projectMapper;
    private final AreaMapper areaMapper;
    private final ZoneMapper zoneMapper;

    public OrganizationService(OrgMapper orgMapper, UserMapper userMapper,
                               ProjectMapper projectMapper, AreaMapper areaMapper,
                               ZoneMapper zoneMapper) {
        this.orgMapper = orgMapper;
        this.userMapper = userMapper;
        this.projectMapper = projectMapper;
        this.areaMapper = areaMapper;
        this.zoneMapper = zoneMapper;
    }

    /** 系统管理员看全部单位，单位管理者只看本单位，其他角色无权查看 */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.params(request);
        if (!me.isAdmin()) {
            if (!me.isOrgManager()) {
                throw BizException.forbidden("仅系统管理员和单位管理者可查看单位列表");
            }
            p.put("orgId", me.getOrgId());
        }
        return PageResult.of(p, () -> orgMapper.count(p), page -> orgMapper.page(p));
    }

    public Map<String, Object> detail(Long id) {
        LoginUser me = Current.require();
        Organization org = find(id);
        if (!me.isAdmin() && (me.getOrgId() == null || !me.getOrgId().equals(id))) {
            throw BizException.forbidden(DENIED);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", org.getId());
        out.put("name", org.getName());
        out.put("intro", org.getIntro());
        out.put("status", org.getStatus());
        out.put("created_at", org.getCreatedAt());
        out.putAll(orgMapper.usage(id));
        // 是否可维护单位信息、是否可维护成员，页面据此决定按钮是否可用
        out.put("can_manage", me.isAdmin());
        out.put("can_manage_members", me.isAdmin() || me.isOrgManager());
        return out;
    }

    /** 登录用户的单位下拉：管理员看全部启用单位，其他用户只看本单位 */
    public List<Map<String, Object>> options(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.params(request);
        p.put("status", "ACTIVE");
        if (!me.isAdmin()) {
            if (me.getOrgId() == null) {
                p.put("orgId", -1L);
            } else {
                p.put("orgId", me.getOrgId());
            }
        }
        return orgMapper.selectOptions(p);
    }

    @OpLog(value = "新增单位", bizType = "ORGANIZATION")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        Current.requireAdmin("仅系统管理员可新增单位");
        Organization org = new Organization();
        org.setName(AreaSupport.text(body, "name", 64, "单位名称"));
        if (org.getName() == null) {
            throw BizException.badRequest("单位名称不能为空");
        }
        checkName(org.getName(), null);
        org.setIntro(AreaSupport.text(body, "intro", 500, "单位简介"));
        String status = AreaSupport.status(body.get("status"), "DISABLED");
        org.setStatus(status == null ? "ACTIVE" : status);
        orgMapper.insert(org);
        return org.getId();
    }

    @OpLog(value = "修改单位", bizType = "ORGANIZATION")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        Current.requireAdmin("仅系统管理员可修改单位");
        Organization org = find(id);
        String name = AreaSupport.text(body, "name", 64, "单位名称");
        if (name != null) {
            checkName(name, id);
            org.setName(name);
        }
        String intro = AreaSupport.text(body, "intro", 500, "单位简介");
        if (intro != null || body.containsKey("intro")) {
            org.setIntro(intro);
        }
        String status = AreaSupport.status(body.get("status"), "DISABLED");
        if (status != null) {
            org.setStatus(status);
        }
        orgMapper.update(org);
    }

    /** 单位名称是唯一键，已删除的单位也占用名称，需一并校验 */
    private void checkName(String name, Long selfId) {
        Organization same = orgMapper.selectByName(name);
        if (same != null && !same.getId().equals(selfId)) {
            throw BizException.conflict(same.getIsDeleted() != null && same.getIsDeleted() == 1
                    ? "该名称的单位已被删除，名称仍被占用，请更换名称" : "单位名称已存在");
        }
    }

    /** 逻辑删除；仍有成员、项目或作业区时拒绝并说明原因 */
    @OpLog(value = "删除单位", bizType = "ORGANIZATION")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Current.requireAdmin("仅系统管理员可删除单位");
        find(id);
        Map<String, Object> usage = orgMapper.usage(id);
        List<String> reasons = new ArrayList<>();
        if (num(usage.get("member_count")) > 0) {
            reasons.add("成员 " + num(usage.get("member_count")) + " 人");
        }
        if (num(usage.get("project_count")) > 0) {
            reasons.add("项目 " + num(usage.get("project_count")) + " 个");
        }
        if (num(usage.get("area_count")) > 0) {
            reasons.add("作业区 " + num(usage.get("area_count")) + " 个");
        }
        if (!reasons.isEmpty()) {
            throw BizException.conflict("单位下仍有" + String.join("、", reasons) + "，请先移出成员并删除项目、作业区");
        }
        orgMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除单位", bizType = "ORGANIZATION")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDelete(List<Long> ids) {
        Current.requireAdmin("仅系统管理员可批量删除单位");
        return BatchResult.run(ids == null ? List.of() : ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    // ------------------------------------------------------------------
    // 成员
    // ------------------------------------------------------------------

    private static long num(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    public List<Map<String, Object>> members(Long orgId) {
        requireMemberManager(orgId);
        return orgMapper.members(orgId, null);
    }

    /** 全部有效用户（带单位名），仅系统管理员可用：为任意单位指定负责人时使用 */
    public List<Map<String, Object>> userOptions() {
        Current.requireAdmin("仅系统管理员可查询全部用户");
        return orgMapper.selectUserOptions();
    }

    /** 单位有效成员下拉，用于选择负责人；本单位任何成员都可查看 */
    public List<Map<String, Object>> memberOptions(Long orgId) {
        LoginUser me = Current.require();
        if (!me.isAdmin() && (me.getOrgId() == null || !me.getOrgId().equals(orgId))) {
            throw BizException.forbidden(DENIED);
        }
        return orgMapper.memberOptions(orgId);
    }

    /**
     * 添加成员 {userId, duty}。
     * 用户不能同时属于其他单位：user.org_id 已是别的单位时返回 409。
     * 以前被移出的成员重新加入时，恢复原成员记录。
     */
    @OpLog(value = "添加单位成员", bizType = "ORG_MEMBER")
    @Transactional(rollbackFor = Exception.class)
    public void addMember(Long orgId, Map<String, Object> body) {
        requireMemberManager(orgId);
        find(orgId);
        Long userId = AreaSupport.requireNum(body.get("userId"), "用户");
        String duty = AreaSupport.text(body, "duty", 64, "成员职责");
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.badRequest("所选用户不存在");
        }
        if (user.getOrgId() != null && !user.getOrgId().equals(orgId)) {
            throw BizException.conflict("该用户已属于其他单位，一个用户不能同时属于两个单位");
        }
        Map<String, Object> existing = orgMapper.selectMember(orgId, userId);
        if (existing != null && "ACTIVE".equals(String.valueOf(existing.get("status")))) {
            throw BizException.conflict("该用户已是本单位成员");
        }
        if (existing != null) {
            orgMapper.updateMember(num(existing.get("member_id")), duty == null ? null : duty, "ACTIVE");
        } else {
            orgMapper.insertMember(orgId, userId, duty);
        }
        // 账号管理里创建的账号可能已带 org_id，这里保证两者一致
        if (user.getOrgId() == null) {
            userMapper.updateOrg(userId, orgId);
        }
    }

    /**
     * 移出单位：成员关系置为 DISABLED，并清空该用户的 user.org_id（仅当仍指向本单位）。
     * 该用户仍是本项目或作业区（分区）负责人时不能移出，需先改派负责人。
     */
    @OpLog(value = "移出单位成员", bizType = "ORG_MEMBER")
    @Transactional(rollbackFor = Exception.class)
    public void removeMember(Long orgId, Long userId) {
        requireMemberManager(orgId);
        Map<String, Object> member = orgMapper.selectMember(orgId, userId);
        if (member == null || !"ACTIVE".equals(String.valueOf(member.get("status")))) {
            throw BizException.notFound("该用户不是本单位的有效成员");
        }
        if (projectMapper.countLeadingInOrg(orgId, userId) > 0) {
            throw BizException.conflict("该成员仍是本单位项目的负责人，请先改派项目负责人");
        }
        if (areaMapper.countManagingInOrg(orgId, userId) > 0) {
            throw BizException.conflict("该成员仍是本单位作业区的负责人，请先改派作业区负责人");
        }
        if (zoneMapper.countManagingInOrg(orgId, userId) > 0) {
            throw BizException.conflict("该成员仍是本单位作业分区的负责人，请先改派分区负责人");
        }
        orgMapper.updateMember(num(member.get("member_id")), null, "DISABLED");
        orgMapper.clearUserOrg(userId, orgId);
        projectMapper.deleteMemberOfOrg(orgId, userId);
    }

    /** 只有系统管理员或本单位的管理者可以维护成员关系 */
    private LoginUser requireMemberManager(Long orgId) {
        LoginUser me = Current.require();
        if (me.isAdmin()) {
            return me;
        }
        if (!me.isOrgManager() || me.getOrgId() == null || !me.getOrgId().equals(orgId)) {
            throw BizException.forbidden(DENIED);
        }
        return me;
    }

    private Organization find(Long id) {
        Organization org = orgMapper.selectById(id);
        if (org == null) {
            throw BizException.notFound("单位不存在");
        }
        return org;
    }
}
