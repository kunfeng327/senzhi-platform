package com.senzhi.auth.service;

import com.senzhi.auth.entity.Role;
import com.senzhi.auth.entity.User;
import com.senzhi.auth.mapper.RoleMapper;
import com.senzhi.auth.mapper.UserMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.PasswordUtil;
import com.senzhi.common.util.Queries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账号与权限管理（系统管理员 / 超级管理员）。
 * 规则：超级管理员不能经公开注册或修改前端参数获得；禁止删除、停用或降权最后一个有效超级管理员。
 */
@Service
public class UserService {

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;

    public UserService(UserMapper userMapper, RoleMapper roleMapper) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
    }

    public PageResult<Map<String, Object>> page(Map<String, Object> p) {
        Current.requireAdmin("仅管理员可查询账号列表");
        return PageResult.of(p, () -> userMapper.count(p), page -> userMapper.page(p));
    }

    /** 管理员创建账号；单位管理者只能创建本单位成员 */
    @OpLog(value = "创建账号", bizType = "USER")
    @Transactional
    public User create(Map<String, Object> body) {
        LoginUser me = Current.require();
        boolean orgManager = me.isOrgManager() && !me.isAdmin();
        if (!me.isAdmin() && !orgManager) {
            throw BizException.forbidden("无权创建账号");
        }
        String username = Queries.require((String) body.get("username"), "用户名");
        String password = body.get("password") == null ? "123456" : (String) body.get("password");
        if (!username.matches("[A-Za-z0-9_]{4,20}")) {
            throw BizException.badRequest("用户名须为 4-20 位字母、数字或下划线");
        }
        if (userMapper.selectByUsername(username) != null) {
            throw BizException.conflict("用户名已存在");
        }
        Long orgId = orgManager ? me.getOrgId() : Queries.longOf(str(body.get("orgId")), "单位");
        Set<String> roleCodes = wantedRoles(body.get("roleCodes"), Set.of(LoginUser.USER));

        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(PasswordUtil.hash(password));
        user.setRealName(Queries.require((String) body.get("realName"), "姓名"));
        user.setEmail(Queries.optional((String) body.get("email"), 64, "邮箱"));
        user.setPhone(Queries.optional((String) body.get("phone"), 20, "电话"));
        user.setOrgId(orgId);
        user.setSecurityQuestion(Queries.optional((String) body.get("securityQuestion"), 128, "安全问题")
                == null ? "我的默认安全问题是什么？" : (String) body.get("securityQuestion"));
        user.setSecurityAnswerHash(PasswordUtil.hash(
                body.get("securityAnswer") == null ? "123456" : (String) body.get("securityAnswer")));
        userMapper.insert(user);
        grantRoles(me, user.getId(), roleCodes);
        return user;
    }

    @OpLog(value = "修改账号信息", bizType = "USER")
    @Transactional
    public void update(Long id, Map<String, Object> body) {
        LoginUser me = requireManagerOf(id);
        User user = userMapper.selectById(id);
        if (user == null) {
            throw BizException.notFound("账号不存在");
        }
        User change = new User();
        change.setId(id);
        change.setRealName(body.get("realName") == null ? user.getRealName()
                : Queries.require((String) body.get("realName"), "姓名"));
        change.setEmail(body.get("email") == null ? user.getEmail() : (String) body.get("email"));
        change.setPhone(body.get("phone") == null ? user.getPhone() : (String) body.get("phone"));
        userMapper.updateProfile(change);
        if (me.isAdmin() && body.get("orgId") != null) {
            userMapper.updateOrg(id, Queries.longOf(str(body.get("orgId")), "单位"));
        }
    }

    /**
     * 角色授权：只有超级管理员可以授予或撤销 SUPER_ADMIN；
     * 单位管理者只能在本单位范围内授予 USER、WORKER。
     */
    @OpLog(value = "角色授权", bizType = "USER")
    @Transactional
    public void updateRoles(Long id, String roleCodes) {
        LoginUser me = requireManagerOf(id);
        Set<String> wanted = wantedRoles(roleCodes, Set.of());
        grantRoles(me, id, wanted);
    }

    private void grantRoles(LoginUser me, Long userId, Set<String> wanted) {
        if (!me.isSuper() && wanted.contains(LoginUser.SUPER_ADMIN)) {
            throw BizException.forbidden("只有超级管理员可以授予超级管理员权限");
        }
        if (!me.isAdmin() && !me.isSuper()) {
            for (String code : wanted) {
                if (!LoginUser.USER.equals(code) && !LoginUser.WORKER.equals(code)) {
                    throw BizException.forbidden("单位管理者只能授予普通用户或作业人员角色");
                }
            }
        }
        User target = userMapper.selectById(userId);
        Set<String> current = new java.util.HashSet<>(userMapper.selectRoleCodes(userId));
        if ("ACTIVE".equals(target.getStatus()) && current.contains(LoginUser.SUPER_ADMIN)
                && !wanted.contains(LoginUser.SUPER_ADMIN)
                && roleMapper.countActiveUsers(LoginUser.SUPER_ADMIN) <= 1) {
            throw BizException.conflict("禁止降权最后一个有效超级管理员");
        }
        for (Role role : roleMapper.selectAll()) {
            boolean had = current.contains(role.getCode());
            boolean want = wanted.contains(role.getCode());
            if (want && !had) {
                roleMapper.grant(userId, role.getId(), me.getId());
            } else if (!want && had) {
                roleMapper.revoke(userId, role.getId());
            }
        }
    }

    /** 禁用与恢复；禁用后该账号不得继续提交业务数据 */
    @OpLog(value = "启用或禁用账号", bizType = "USER")
    @Transactional
    public void updateStatus(Long id, String status) {
        LoginUser me = requireManagerOf(id);
        if (id.equals(me.getId())) {
            throw BizException.conflict("不能禁用当前登录账号");
        }
        if ("DISABLED".equals(status) && isLastSuper(id)) {
            throw BizException.conflict("禁止停用最后一个有效超级管理员");
        }
        userMapper.updateStatus(id, "DISABLED".equals(status) ? "DISABLED" : "ACTIVE");
    }

    /** 删除账号为逻辑删除，历史记录不受影响 */
    @OpLog(value = "删除账号", bizType = "USER")
    @Transactional
    public void delete(Long id) {
        LoginUser me = requireManagerOf(id);
        if (id.equals(me.getId())) {
            throw BizException.conflict("不能删除当前登录账号");
        }
        if (userMapper.selectById(id) == null) {
            throw BizException.notFound("账号不存在");
        }
        if (isLastSuper(id)) {
            throw BizException.conflict("禁止删除最后一个有效超级管理员");
        }
        userMapper.updateStatus(id, "DISABLED");
        userMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除账号", bizType = "USER")
    public BatchResult batchDelete(List<Long> ids) {
        Current.requireAdmin("仅管理员可批量删除账号");
        return BatchResult.run(ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    private boolean isLastSuper(Long id) {
        return userMapper.selectRoleCodes(id).contains(LoginUser.SUPER_ADMIN)
                && roleMapper.countActiveUsers(LoginUser.SUPER_ADMIN) <= 1;
    }

    @OpLog(value = "管理员重置密码", bizType = "USER")
    @Transactional
    public void resetPassword(Long id, String newPassword) {
        requireManagerOf(id);
        if (newPassword == null || newPassword.length() < 6 || newPassword.length() > 20) {
            throw BizException.badRequest("密码长度须为 6-20 位");
        }
        userMapper.updatePassword(id, PasswordUtil.hash(newPassword));
    }

    /** 单位管理者只能管理本单位账号；管理员不受限 */
    private LoginUser requireManagerOf(Long userId) {
        LoginUser me = Current.require();
        if (me.isAdmin()) {
            return me;
        }
        if (me.isOrgManager()) {
            User target = userMapper.selectById(userId);
            if (target == null || me.getOrgId() == null || !me.getOrgId().equals(target.getOrgId())) {
                throw BizException.forbidden("只能管理本单位账号");
            }
            return me;
        }
        throw BizException.forbidden("无权管理账号");
    }

    private Set<String> wantedRoles(Object roleCodes, Set<String> defaults) {
        if (roleCodes == null) {
            return new java.util.LinkedHashSet<>(defaults);
        }
        Set<String> set = new java.util.LinkedHashSet<>();
        for (String code : str(roleCodes).split(",")) {
            if (code.isBlank()) {
                continue;
            }
            if (roleMapper.selectByCode(code.trim()) == null) {
                throw BizException.badRequest("角色不存在：" + code);
            }
            set.add(code.trim());
        }
        set.add(LoginUser.USER);
        return set;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    public List<Map<String, Object>> findByIds(List<Long> ids) {
        return ids == null || ids.isEmpty() ? List.of()
                : userMapper.selectByIds(ids);
    }
}
