package com.senzhi.common.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * JSON 工具：边界、矩形框、计划快照等 JSON 字段的读写与格式校验。
 */
public final class JsonUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private JsonUtil() {
    }

    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalArgumentException("JSON 序列化失败", ex);
        }
    }

    public static Map<String, Object> parseObject(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception ex) {
            throw new IllegalArgumentException("JSON 格式错误");
        }
    }

    public static List<Object> parseArray(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<Object>>() {
            });
        } catch (Exception ex) {
            throw new IllegalArgumentException("JSON 格式错误");
        }
    }

    public static boolean isValid(String json) {
        try {
            MAPPER.readTree(json);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    public static List<List<Number>> toPoints(Object raw) {
        if (!(raw instanceof List)) {
            throw new IllegalArgumentException("坐标格式错误");
        }
        List<List<Number>> points = new java.util.ArrayList<>();
        for (Object item : (List<?>) raw) {
            if (item instanceof List && ((List<?>) item).size() >= 2) {
                List<?> pair = (List<?>) item;
                points.add(List.of((Number) pair.get(0), (Number) pair.get(1)));
            }
        }
        return points;
    }

    public static double num(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        throw new IllegalArgumentException("坐标格式错误");
    }
}
