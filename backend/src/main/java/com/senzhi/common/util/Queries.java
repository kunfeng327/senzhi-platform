package com.senzhi.common.util;

import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;

import javax.servlet.http.HttpServletRequest;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

/**
 * 把请求参数整理成 Mapper 查询参数 p：
 * p.pageNum / p.pageSize / p.offset / p.limit 为分页参数，p.kw 为关键词，
 * 其余请求参数原样放入，Mapper 中以 #{p.xxx} 引用。
 */
public final class Queries {

    private Queries() {
    }

    public static Map<String, Object> params(HttpServletRequest request) {
        Map<String, Object> p = new HashMap<>();
        int pageNum = intOf(request.getParameter("pageNum"), 1);
        int pageSize = intOf(request.getParameter("pageSize"), 10);
        pageNum = Math.max(1, Math.min(pageNum, 100000));
        pageSize = Math.max(1, Math.min(pageSize, 100));
        p.put("pageNum", pageNum);
        p.put("pageSize", pageSize);
        p.put("offset", (pageNum - 1) * pageSize);
        p.put("limit", pageSize);
        String kw = request.getParameter("kw");
        p.put("kw", kw == null || kw.isBlank() ? null : kw.trim());

        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (!name.matches("[A-Za-z_][A-Za-z0-9_]*") || p.containsKey(name)) {
                continue;
            }
            String value = request.getParameter(name);
            p.put(name, value == null || value.isBlank() ? null : value.trim());
        }
        return p;
    }

    /** 追加数据范围：列别名由服务端给定 */
    public static Map<String, Object> scoped(HttpServletRequest request, LoginUser me,
                                             String userColumn, String orgColumn) {
        Map<String, Object> p = params(request);
        p.put("scope", me.scope(userColumn, orgColumn));
        return p;
    }

    public static Map<String, Object> all(HttpServletRequest request) {
        Map<String, Object> p = params(request);
        p.put("scope", Scope.all());
        return p;
    }

    /** 必填字符串校验 */
    public static String require(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw BizException.badRequest(fieldName + "不能为空");
        }
        return value.trim();
    }

    public static String optional(String value, int maxLength, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() > maxLength) {
            throw BizException.badRequest(fieldName + "不能超过" + maxLength + "个字符");
        }
        return value.trim();
    }

    public static int intOf(String value, int defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("参数格式错误：" + value);
        }
    }

    public static double doubleOf(String value, String fieldName) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception ex) {
            throw BizException.badRequest(fieldName + "必须是数字");
        }
    }

    public static Long longOf(String value, String fieldName) {
        try {
            return value == null || value.isBlank() ? null : Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(fieldName + "格式错误");
        }
    }
}
