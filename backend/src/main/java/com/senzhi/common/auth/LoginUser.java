package com.senzhi.common.auth;

import java.util.Set;

/**
 * 当前登录用户（每次请求从数据库重新加载，账号禁用、角色调整后立即生效）。
 * 密码摘要等敏感字段不放入会话。
 */
public class LoginUser {

    private Long id;
    private String username;
    private String realName;
    private Long orgId;
    private String status;
    /** 角色编码集合，如 SUPER_ADMIN、ADMIN、EXPERT、WORKER、ORG_MANAGER、USER */
    private Set<String> roles;
    /** 进入系统后的默认工作台 */
    private String home;

    public static final String SYSTEM = "SYSTEM";
    public static final String SUPER_ADMIN = "SUPER_ADMIN";
    public static final String ADMIN = "ADMIN";
    public static final String EXPERT = "EXPERT";
    public static final String WORKER = "WORKER";
    public static final String ORG_MANAGER = "ORG_MANAGER";
    public static final String USER = "USER";

    public boolean isSuper() {
        return roles != null && roles.contains(SUPER_ADMIN);
    }

    public boolean isAdmin() {
        return isSuper() || (roles != null && roles.contains(ADMIN));
    }

    public boolean hasRole(String code) {
        return roles != null && roles.contains(code);
    }

    public boolean isExpert() {
        return hasRole(EXPERT);
    }

    public boolean isOrgManager() {
        return hasRole(ORG_MANAGER);
    }

    public boolean isWorker() {
        return hasRole(WORKER);
    }

    public String getDisplayName() {
        return realName == null || realName.isBlank() ? username : realName;
    }

    /**
     * 业务数据范围：超级管理员和系统管理员为全系统，单位管理者为本单位，其余为本人。
     */
    public String scopeType() {
        if (isAdmin()) {
            return Scope.ALL;
        }
        if (isOrgManager()) {
            return Scope.ORG;
        }
        return Scope.SELF;
    }

    /**
     * 按表别名生成数据范围条件，别名由服务端代码给定，不接受前端参数。
     */
    public Scope scope(String userColumn, String orgColumn) {
        return new Scope(scopeType(), id, orgId, userColumn, orgColumn);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public Long getOrgId() {
        return orgId;
    }

    public void setOrgId(Long orgId) {
        this.orgId = orgId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public void setRoles(Set<String> roles) {
        this.roles = roles;
    }

    public String getHome() {
        return home;
    }

    public void setHome(String home) {
        this.home = home;
    }
}
