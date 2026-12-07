package com.senzhi.common.util;

import com.senzhi.common.exception.BizException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 空间计算工具：WGS84 十进制度坐标，经度 longitude 在前、纬度 latitude 在后。
 * 边界 JSON 约定：
 *   RECT     [[lng,lat] 左下角, [lng,lat] 右上角]
 *   CIRCLE   {"center":[lng,lat],"radius":米}
 *   POLYGON  [[lng,lat], ...] 闭合顶点，按顶点顺序连线
 */
public final class GeoUtil {

    public static final String RECT = "RECT";
    public static final String CIRCLE = "CIRCLE";
    public static final String POLYGON = "POLYGON";

    private static final double EARTH_RADIUS = 6371008.8;

    private GeoUtil() {
    }

    /** 边界：points 对 RECT 为两角点，对 POLYGON 为顶点，对 CIRCLE 仅存圆心 */
    public static class Boundary {
        public String type;
        public List<double[]> points = new ArrayList<>();
        public double radius;

        public String type() {
            return type;
        }

        /** 中心点（仅用于定位视图） */
        public double[] center() {
            if (CIRCLE.equals(type) || RECT.equals(type)) {
                double[] a = points.get(0);
                double[] b = points.get(points.size() - 1);
                return new double[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2};
            }
            double lng = 0;
            double lat = 0;
            for (double[] p : points) {
                lng += p[0];
                lat += p[1];
            }
            return new double[]{lng / points.size(), lat / points.size()};
        }

        public boolean contains(double lng, double lat) {
            return GeoUtil.contains(this, lng, lat);
        }

        public boolean isEmpty() {
            return type == null || points.isEmpty();
        }

        public Map<String, Object> toJson() {
            return Map.of("type", type, "points", points, "radius", radius);
        }
    }

    /** 解析并校验边界，不合法时抛出 400 */
    public static Boundary parseBoundary(String json) {
        if (json == null || json.isBlank()) {
            throw BizException.badRequest("边界不能为空");
        }
        Object raw;
        // 按首个字符判断结构：矩形/多边形是数组，圆形是对象。
        // 不能拿 parseObject 的返回值做判断——它对数组输入直接抛异常，会把合法的矩形当成格式错误。
        String trimmed = json.trim();
        try {
            raw = trimmed.startsWith("[") ? JsonUtil.parseArray(trimmed) : JsonUtil.parseObject(trimmed);
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("边界 JSON 格式错误");
        }
        Boundary b = new Boundary();
        if (raw instanceof Map) {
            Map<String, Object> m = (Map<String, Object>) raw;
            double[] center = centerOf(m.get("center"));
            if (center == null) {
                throw BizException.badRequest("圆形边界缺少圆心");
            }
            b.type = CIRCLE;
            b.points.add(center);
            Object r = m.get("radius");
            if (!(r instanceof Number) || ((Number) r).doubleValue() <= 0) {
                throw BizException.badRequest("圆形边界半径必须大于 0");
            }
            b.radius = ((Number) r).doubleValue();
        } else if (raw instanceof List) {
            List<List<Number>> pts = JsonUtil.toPoints(raw);
            if (pts.size() == 2) {
                b.type = RECT;
            } else if (pts.size() >= 3) {
                b.type = POLYGON;
            } else {
                throw BizException.badRequest("边界顶点数量不足");
            }
            for (List<Number> p : pts) {
                b.points.add(new double[]{p.get(0).doubleValue(), p.get(1).doubleValue()});
            }
        } else {
            throw BizException.badRequest("边界 JSON 格式错误");
        }
        validate(b);
        return b;
    }

    /**
     * 圆心支持两种写法：[lng,lat] 与 [[lng,lat]]，前端地图组件用的是第一种。
     * 无法识别时返回 null
     */
    private static double[] centerOf(Object raw) {
        if (!(raw instanceof List)) {
            return null;
        }
        List<?> list = (List<?>) raw;
        if (list.size() >= 2 && list.get(0) instanceof Number && list.get(1) instanceof Number) {
            return new double[]{((Number) list.get(0)).doubleValue(), ((Number) list.get(1)).doubleValue()};
        }
        List<List<Number>> pts = JsonUtil.toPoints(list);
        if (!pts.isEmpty()) {
            return new double[]{pts.get(0).get(0).doubleValue(), pts.get(0).get(1).doubleValue()};
        }
        return null;
    }

    public static void validate(Boundary b) {
        if (CIRCLE.equals(b.type)) {
            checkCoord(b.points.get(0)[0], b.points.get(0)[1]);
            if (b.radius <= 0 || b.radius > 50000) {
                throw BizException.badRequest("圆形边界半径须在 0-50000 米之间");
            }
            return;
        }
        for (double[] p : b.points) {
            checkCoord(p[0], p[1]);
        }
        if (RECT.equals(b.type)) {
            double[] a = b.points.get(0);
            double[] z = b.points.get(1);
            double minLng = Math.min(a[0], z[0]);
            double maxLng = Math.max(a[0], z[0]);
            double minLat = Math.min(a[1], z[1]);
            double maxLat = Math.max(a[1], z[1]);
            if (maxLng - minLng < 1e-6 || maxLat - minLat < 1e-6) {
                throw BizException.badRequest("矩形边界面积无效");
            }
            b.points.set(0, new double[]{minLng, minLat});
            b.points.set(1, new double[]{maxLng, maxLat});
            return;
        }
        // 多边形：有效面积且无自交
        int n = b.points.size();
        double area = 0;
        for (int i = 0; i < n; i++) {
            double[] p = b.points.get(i);
            double[] q = b.points.get((i + 1) % n);
            area += p[0] * q[1] - q[0] * p[1];
        }
        if (Math.abs(area) < 1e-10) {
            throw BizException.badRequest("多边形边界面积无效");
        }
        for (int i = 0; i < n; i++) {
            double[] a1 = b.points.get(i);
            double[] a2 = b.points.get((i + 1) % n);
            for (int j = i + 1; j < n; j++) {
                boolean adjacent = j == i + 1 || (i == 0 && j == n - 1);
                if (adjacent) {
                    continue;
                }
                double[] b1 = b.points.get(j);
                double[] b2 = b.points.get((j + 1) % n);
                if (segmentsCross(a1, a2, b1, b2)) {
                    throw BizException.badRequest("多边形边界不能自交");
                }
            }
        }
    }

    private static boolean segmentsCross(double[] p1, double[] p2, double[] p3, double[] p4) {
        double d1 = cross(p3, p4, p1);
        double d2 = cross(p3, p4, p2);
        double d3 = cross(p1, p2, p3);
        double d4 = cross(p1, p2, p4);
        return ((d1 > 0) != (d2 > 0)) && ((d3 > 0) != (d4 > 0));
    }

    private static double cross(double[] a, double[] b, double[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }

    public static void checkCoord(double lng, double lat) {
        if (Double.isNaN(lng) || Double.isNaN(lat)
                || lng < -180 || lng > 180 || lat < -90 || lat > 90) {
            throw BizException.badRequest("经度须在 -180 至 180 之间，纬度须在 -90 至 90 之间");
        }
    }

    /** 两点间球面距离（米） */
    public static double distance(double lng1, double lat1, double lng2, double lat2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    public static boolean contains(Boundary b, double lng, double lat) {
        if (b == null || b.isEmpty()) {
            return false;
        }
        if (CIRCLE.equals(b.type)) {
            double[] c = b.points.get(0);
            return distance(c[0], c[1], lng, lat) <= b.radius;
        }
        if (RECT.equals(b.type)) {
            double[] sw = b.points.get(0);
            double[] ne = b.points.get(1);
            return lng >= sw[0] && lng <= ne[0] && lat >= sw[1] && lat <= ne[1];
        }
        boolean inside = false;
        int n = b.points.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double[] pi = b.points.get(i);
            double[] pj = b.points.get(j);
            boolean crossEdge = (pi[1] > lat) != (pj[1] > lat);
            if (crossEdge) {
                double lngAt = (pj[0] - pi[0]) * (lat - pi[1]) / (pj[1] - pi[1]) + pi[0];
                if (lng < lngAt) {
                    inside = !inside;
                }
            }
        }
        return inside;
    }

    /** 用于判断“内层边界完全位于外层内”的采样点：顶点及各边中点，圆取圆心与圆周点 */
    public static List<double[]> samples(Boundary b) {
        List<double[]> out = new ArrayList<>();
        if (CIRCLE.equals(b.type)) {
            double[] c = b.points.get(0);
            out.add(c);
            for (int i = 0; i < 16; i++) {
                double bearing = Math.toRadians(i * 22.5);
                out.add(offset(c[0], c[1], b.radius, bearing));
            }
            return out;
        }
        int n = b.points.size();
        if (RECT.equals(b.type)) {
            double[] sw = b.points.get(0);
            double[] ne = b.points.get(1);
            out.add(sw);
            out.add(ne);
            out.add(new double[]{sw[0], ne[1]});
            out.add(new double[]{ne[0], sw[1]});
            out.add(b.center());
            return out;
        }
        for (int i = 0; i < n; i++) {
            double[] p = b.points.get(i);
            double[] q = b.points.get((i + 1) % n);
            out.add(p);
            out.add(new double[]{(p[0] + q[0]) / 2, (p[1] + q[1]) / 2});
        }
        return out;
    }

    /** 内层边界的采样点全部落在外层边界内，视为完全位于其中 */
    public static boolean contains(Boundary outer, Boundary inner) {
        if (outer == null || outer.isEmpty() || inner == null) {
            return false;
        }
        for (double[] p : samples(inner)) {
            if (!contains(outer, p[0], p[1])) {
                return false;
            }
        }
        return true;
    }

    /** 边界之间的最小距离（米），用于重叠提示 */
    public static double minDistance(Boundary a, Boundary b) {
        double min = Double.MAX_VALUE;
        for (double[] p : samples(a)) {
            if (contains(b, p[0], p[1])) {
                return 0;
            }
            for (double[] q : samples(b)) {
                min = Math.min(min, distance(p[0], p[1], q[0], q[1]));
            }
        }
        for (double[] q : samples(b)) {
            if (contains(a, q[0], q[1])) {
                return 0;
            }
        }
        return min;
    }

    /** 从起点沿方位角移动指定距离 */
    public static double[] offset(double lng, double lat, double meters, double bearing) {
        double d = meters / EARTH_RADIUS;
        double lat1 = Math.toRadians(lat);
        double lng1 = Math.toRadians(lng);
        double lat2 = Math.asin(Math.sin(lat1) * Math.cos(d) + Math.cos(lat1) * Math.sin(d) * Math.cos(bearing));
        double lng2 = lng1 + Math.atan2(Math.sin(bearing) * Math.sin(d) * Math.cos(lat1),
                Math.cos(d) - Math.sin(lat1) * Math.sin(lat2));
        return new double[]{Math.toDegrees(lng2), Math.toDegrees(lat2)};
    }

    /** 边界外接框 [minLng, minLat, maxLng, maxLat] */
    public static double[] bbox(Boundary b) {
        if (CIRCLE.equals(b.type)) {
            double[] c = b.points.get(0);
            double dLat = Math.toDegrees(b.radius / EARTH_RADIUS);
            double dLng = dLat / Math.max(0.1, Math.cos(Math.toRadians(c[1])));
            return new double[]{c[0] - dLng, c[1] - dLat, c[0] + dLng, c[1] + dLat};
        }
        double[] s = samples(b).get(0);
        double[] box = {s[0], s[1], s[0], s[1]};
        for (double[] p : b.points) {
            box[0] = Math.min(box[0], p[0]);
            box[1] = Math.min(box[1], p[1]);
            box[2] = Math.max(box[2], p[0]);
            box[3] = Math.max(box[3], p[1]);
        }
        return box;
    }
}
