package com.senzhi.common.auth;

/**
 * 数据范围，配合 BaseSql.scope 片段使用。
 */
public class Scope {

    public static final String ALL = "ALL";
    public static final String ORG = "ORG";
    public static final String SELF = "SELF";

    private final String type;
    private final Long userId;
    private final Long orgId;
    private final String userColumn;
    private final String orgColumn;

    public Scope(String type, Long userId, Long orgId, String userColumn, String orgColumn) {
        this.type = type;
        this.userId = userId;
        this.orgId = orgId;
        this.userColumn = userColumn;
        this.orgColumn = orgColumn;
    }

    /** 全系统范围（超级管理员统计等场景） */
    public static Scope all() {
        return new Scope(ALL, null, null, null, null);
    }

    public String getType() {
        return type;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getOrgId() {
        return orgId;
    }

    public String getUserColumn() {
        return userColumn;
    }

    public String getOrgColumn() {
        return orgColumn;
    }
}
