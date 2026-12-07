package com.senzhi.auth.service;

import com.senzhi.auth.entity.Role;
import com.senzhi.auth.entity.User;
import com.senzhi.auth.mapper.RoleMapper;
import com.senzhi.auth.mapper.UserMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.log.OpLogService;
import com.senzhi.common.util.PasswordUtil;
import com.senzhi.common.util.Queries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 登录、注册、重置密码、个人信息。登录状态由 HttpSession 维护。
 */
@Service
public class AuthService {

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final OpLogService opLogService;

    public AuthService(UserMapper userMapper, RoleMapper roleMapper, OpLogService opLogService) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.opLogService = opLogService;
    }

    /** 公开注册只能获得普通用户角色，不能通过注册参数获得任何特权角色 */
    @OpLog(value = "注册账号", bizType = "USER")
    @Transactional
    public User register(Map<String, String> body) {
        String username = Queries.require(body.get("username"), "用户名");
        String password = Queries.require(body.get("password"), "密码");
        String realName = Queries.require(body.get("realName"), "姓名");
        String question = Queries.require(body.get("securityQuestion"), "安全问题");
        String answer = Queries.require(body.get("securityAnswer"), "安全问题答案");
        if (!username.matches("[A-Za-z0-9_]{4,20}")) {
            throw BizException.badRequest("用户名须为 4-20 位字母、数字或下划线");
        }
        if (password.length() < 6 || password.length() > 20) {
            throw BizException.badRequest("密码长度须为 6-20 位");
        }
        if (userMapper.selectByUsername(username) != null) {
            throw BizException.conflict("用户名已存在");
        }
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(PasswordUtil.hash(password));
        user.setRealName(Queries.optional(realName, 32, "姓名"));
        user.setEmail(Queries.optional(body.get("email"), 64, "邮箱"));
        user.setPhone(Queries.optional(body.get("phone"), 20, "电话"));
        user.setSecurityQuestion(Queries.optional(question, 128, "安全问题"));
        user.setSecurityAnswerHash(PasswordUtil.hash(answer.trim()));
        try {
            userMapper.insert(user);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            // 并发注册或用户名曾被注销：唯一索引兜底，转成可读的冲突提示
            throw BizException.conflict("用户名已存在");
        }
        Role userRole = roleMapper.selectByCode(LoginUser.USER);
        if (userRole != null) {
            roleMapper.grant(user.getId(), userRole.getId(), user.getId());
        }
        return user;
    }

    /**
     * 登录校验：用户是否存在、账号是否禁用、用户名与密码是否匹配。
     * 登录成功后更换会话标识，防止会话固定。
     */
    public LoginUser login(String username, String password, HttpServletRequest request) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw BizException.badRequest("请输入用户名和密码");
        }
        User user = userMapper.selectByUsername(username.trim());
        if (user == null) {
            opLogService.record(null, username, null, "登录", "USER", null,
                    "登录失败：用户不存在", "FAIL", 0, 0);
            throw BizException.badRequest("用户不存在");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            opLogService.record(user.getId(), username, null, "登录", "USER", user.getId(),
                    "登录失败：账号已被禁用", "FAIL", 0, 0);
            throw BizException.forbidden("账号已被禁用，请联系管理员");
        }
        if (!PasswordUtil.matches(password, user.getPasswordHash())) {
            opLogService.record(user.getId(), username, null, "登录", "USER", user.getId(),
                    "登录失败：用户名与密码不匹配", "FAIL", 0, 0);
            throw BizException.badRequest("用户名与密码不匹配");
        }
        LoginUser me = toLoginUser(user);
        HttpSession old = request.getSession(false);
        if (old != null) {
            old.invalidate();
        }
        HttpSession session = request.getSession(true);
        session.setAttribute("userId", user.getId());
        opLogService.record(user.getId(), username, String.join(",", me.getRoles()),
                "登录", "USER", user.getId(), "登录成功", "SUCCESS", 1, 0);
        return me;
    }

    /** 退出系统：销毁会话，直接访问受限地址须重新鉴权 */
    public void logout(HttpServletRequest request) {
        LoginUser me = Current.get();
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        if (me != null) {
            opLogService.record(me.getId(), me.getUsername(), String.join(",", me.getRoles()),
                    "退出", "USER", me.getId(), "退出系统", "SUCCESS", 1, 0);
        }
    }

    /** 拦截器每次请求调用：账号被禁用或删除后返回 null，会话随即失效 */
    public User findActiveUser(Long id) {
        User user = userMapper.selectById(id);
        return user != null && "ACTIVE".equals(user.getStatus()) ? user : null;
    }

    public LoginUser toLoginUser(User user) {
        List<String> codes = userMapper.selectRoleCodes(user.getId());
        LoginUser me = new LoginUser();
        me.setId(user.getId());
        me.setUsername(user.getUsername());
        me.setRealName(user.getRealName());
        me.setOrgId(user.getOrgId());
        me.setStatus(user.getStatus());
        me.setRoles(new LinkedHashSet<>(codes));
        me.setHome(homeOf(codes));
        return me;
    }

    /** 按最高权限角色决定登录后的入口页面 */
    private String homeOf(List<String> codes) {
        if (codes.contains(LoginUser.SUPER_ADMIN)) {
            return "/pages/statistics/overview";
        }
        if (codes.contains(LoginUser.ADMIN)) {
            return "/pages/auth/users";
        }
        if (codes.contains(LoginUser.ORG_MANAGER)) {
            return "/pages/area/areas";
        }
        if (codes.contains(LoginUser.EXPERT)) {
            return "/pages/expert/questions";
        }
        if (codes.contains(LoginUser.WORKER)) {
            return "/pages/task/my";
        }
        return "/pages/home/mine";
    }

    public LoginUser refresh(LoginUser me) {
        return toLoginUser(userMapper.selectById(me.getId()));
    }

    public String questionOf(String username) {
        User user = username == null ? null : userMapper.selectByUsername(username.trim());
        return user == null ? "" : user.getSecurityQuestion();
    }

    /** 重置密码：回答注册时设置的安全问题，答案以摘要比对 */
    @OpLog(value = "重置密码", bizType = "USER")
    @Transactional
    public void resetPassword(Map<String, String> body) {
        String username = Queries.require(body.get("username"), "用户名");
        String answer = Queries.require(body.get("securityAnswer"), "安全问题答案");
        String newPassword = Queries.require(body.get("newPassword"), "新密码");
        User user = userMapper.selectByUsername(username);
        if (user == null) {
            throw BizException.badRequest("用户不存在");
        }
        if (!PasswordUtil.matches(answer, user.getSecurityAnswerHash())) {
            throw BizException.badRequest("安全问题回答不正确");
        }
        changePassword(user.getId(), newPassword);
    }

    public void changePassword(Long userId, String newPassword) {
        if (newPassword == null || newPassword.length() < 6 || newPassword.length() > 20) {
            throw BizException.badRequest("密码长度须为 6-20 位");
        }
        userMapper.updatePassword(userId, PasswordUtil.hash(newPassword));
    }

    /** 登录用户修改本人密码：须校验原密码 */
    public void changeOwnPassword(String oldPassword, String newPassword) {
        LoginUser me = Current.require();
        User user = userMapper.selectById(me.getId());
        if (!PasswordUtil.matches(oldPassword, user.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        changePassword(user.getId(), newPassword);
        opLogService.detail("修改密码", "USER", me.getId(), "用户自行修改密码");
    }

    public void updateSecurity(String question, String answer) {
        LoginUser me = Current.require();
        userMapper.updateSecurity(me.getId(), Queries.require(question, "安全问题"),
                PasswordUtil.hash(Queries.require(answer, "安全问题答案")));
    }

    /** 本人账号的联系方式与密保问题；密保答案只保存摘要，不返回 */
    public Map<String, String> profileDetail(LoginUser me) {
        User user = userMapper.selectById(me.getId());
        Map<String, String> out = new java.util.LinkedHashMap<>();
        if (user == null) {
            return out;
        }
        out.put("email", user.getEmail());
        out.put("phone", user.getPhone());
        out.put("securityQuestion", user.getSecurityQuestion());
        return out;
    }

    /** 登录用户修改本人基本信息 */
    public LoginUser updateProfile(Map<String, String> body) {
        LoginUser me = Current.require();
        User user = new User();
        user.setId(me.getId());
        user.setRealName(Queries.require(body.get("realName"), "姓名"));
        user.setEmail(Queries.optional(body.get("email"), 64, "邮箱"));
        user.setPhone(Queries.optional(body.get("phone"), 20, "电话"));
        userMapper.updateProfile(user);
        return refresh(me);
    }

    public List<Role> roles() {
        return roleMapper.selectAll();
    }

    /** 可被分派的用户选项：管理员看全部，单位管理者看本单位，其余只看自己 */
    public List<Map<String, Object>> options(Map<String, Object> p) {
        LoginUser me = Current.require();
        if (!me.isAdmin()) {
            if (me.isOrgManager()) {
                p.put("orgId", me.getOrgId());
            } else {
                p.put("scope", new com.senzhi.common.auth.Scope(
                        com.senzhi.common.auth.Scope.SELF, me.getId(), null, "u.id", "u.org_id"));
            }
        }
        return userMapper.page(p);
    }

    public Set<String> toSet(String roleCodes) {
        Set<String> set = new LinkedHashSet<>();
        if (roleCodes != null) {
            for (String code : roleCodes.split(",")) {
                if (!code.isBlank()) {
                    set.add(code.trim());
                }
            }
        }
        return set;
    }
}
