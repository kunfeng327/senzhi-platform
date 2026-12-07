package com.senzhi.common.auth;

import com.senzhi.common.exception.BizException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;

/**
 * 获取当前请求的登录用户，并在服务端执行权限校验。
 */
public final class Current {

    public static final String ATTR = "loginUser";

    private Current() {
    }

    /** 未登录返回 null */
    public static LoginUser get() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return null;
        }
        return (LoginUser) attrs.getAttribute(ATTR, RequestAttributes.SCOPE_REQUEST);
    }

    /** 未登录抛出 401 */
    public static LoginUser require() {
        LoginUser me = get();
        if (me == null) {
            throw new BizException(401, "登录已失效，请重新登录");
        }
        return me;
    }

    public static LoginUser requireRole(String role, String message) {
        LoginUser me = require();
        if (!me.hasRole(role)) {
            throw BizException.forbidden(message);
        }
        return me;
    }

    /** 系统管理员或超级管理员 */
    public static LoginUser requireAdmin(String message) {
        LoginUser me = require();
        if (!me.isAdmin()) {
            throw BizException.forbidden(message);
        }
        return me;
    }

    public static LoginUser requireSuper(String message) {
        LoginUser me = require();
        if (!me.isSuper()) {
            throw BizException.forbidden(message);
        }
        return me;
    }

    /** 数据归属校验：本人、或具有全系统/本单位管理权限 */
    public static void requireOwner(Long ownerId, Long orgId, String message) {
        LoginUser me = require();
        if (me.isAdmin() || me.getId().equals(ownerId)) {
            return;
        }
        if (me.isOrgManager() && me.getOrgId() != null && me.getOrgId().equals(orgId)) {
            return;
        }
        throw BizException.forbidden(message);
    }

    public static void check(boolean ok, String message) {
        if (!ok) {
            throw BizException.forbidden(message);
        }
    }

    public static String ip() {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return null;
        }
        String forwarded = attrs.getRequest().getHeader("X-Forwarded-For");
        return forwarded != null && !forwarded.isBlank()
                ? forwarded.split(",")[0].trim()
                : attrs.getRequest().getRemoteAddr();
    }

    /** 站点根地址（含应用上下文路径），用于拼接文件访问 URL */
    public static String baseUrl() {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return "";
        }
        HttpServletRequest request = attrs.getRequest();
        return request.getScheme() + "://" + request.getServerName()
                + (request.getServerPort() == 80 || request.getServerPort() == 443
                        ? "" : ":" + request.getServerPort())
                + request.getContextPath();
    }
}
