package com.senzhi.area.service;

import com.senzhi.common.exception.BizException;
import com.senzhi.common.util.GeoUtil;

import java.util.Map;

/**
 * 本模块共用的参数整理与边界校验。
 * 请求体里的数字可能是 Integer/Long/Double 或字符串，统一在这里转换。
 */
final class AreaSupport {

    /** boundary 列为 VARCHAR(2000) */
    static final int BOUNDARY_MAX = 2000;

    private AreaSupport() {
    }

    static String str(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }

    /** 可选文本：未传或为空白返回 null，超长抛 400 */
    static String text(Map<String, Object> body, String key, int maxLength, String label) {
        String value = str(body.get(key));
        if (value == null || value.isEmpty()) {
            return null;
        }
        if (maxLength > 0 && value.length() > maxLength) {
            throw BizException.badRequest(label + "不能超过" + maxLength + "个字符");
        }
        return value;
    }

    static Double dbl(Object value, String label) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(label + "必须是数字");
        }
    }

    static Long num(Object value, String label) {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(label + "格式错误");
        }
    }

    static Long requireNum(Object value, String label) {
        Long id = num(value, label);
        if (id == null) {
            throw BizException.badRequest("请选择" + label);
        }
        return id;
    }

    static boolean flag(Object value) {
        return value instanceof Boolean ? (Boolean) value : Boolean.parseBoolean(str(value));
    }

    /** 状态只接受 ACTIVE / DISABLED（项目为 ACTIVE / CLOSED） */
    static String status(Object value, String closedAs) {
        String status = str(value);
        if (status == null) {
            return null;
        }
        String upper = status.toUpperCase();
        if ("ACTIVE".equals(upper) || closedAs.equals(upper)) {
            return upper;
        }
        throw BizException.badRequest("状态只能是 " + closedAs + " 或 ACTIVE");
    }

    /**
     * 校验边界 JSON：非空、坐标合法、面积有效、无自交，且与声明的边界类型一致。
     * 任务发布依赖有效边界，所以作业区和分区保存前都必须通过这里。
     */
    static GeoUtil.Boundary boundary(String json, String type) {
        if (json == null || json.isBlank()) {
            throw BizException.badRequest("边界不能为空");
        }
        if (json.length() > BOUNDARY_MAX) {
            throw BizException.badRequest("边界坐标点过多，请简化边界后重试");
        }
        String wanted = type == null ? null : type.toUpperCase();
        if (!GeoUtil.RECT.equals(wanted) && !GeoUtil.CIRCLE.equals(wanted) && !GeoUtil.POLYGON.equals(wanted)) {
            throw BizException.badRequest("边界类型只能是 RECT、CIRCLE 或 POLYGON");
        }
        GeoUtil.Boundary boundary = GeoUtil.parseBoundary(json);
        if (wanted != null && !wanted.equals(boundary.type)) {
            throw BizException.badRequest("边界类型（" + wanted + "）与边界数据的实际类型（" + boundary.type + "）不一致");
        }
        return boundary;
    }

    static String typeName(String type) {
        return GeoUtil.CIRCLE.equals(type) ? "圆形" : GeoUtil.RECT.equals(type) ? "矩形" : "多边形";
    }
}
