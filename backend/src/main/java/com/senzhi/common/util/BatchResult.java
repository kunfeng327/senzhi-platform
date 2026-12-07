package com.senzhi.common.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 批量操作结果：返回成功项数、失败项数及具体原因。
 */
public class BatchResult {

    private int success;
    private int fail;
    private final List<Map<String, Object>> failures = new ArrayList<>();

    /**
     * 逐项执行校验与删除，单项失败不影响其他项；每项由各自事务保证一致。
     *
     * @param deleter 返回 null 表示成功，否则返回失败原因
     */
    public static BatchResult run(Iterable<Long> ids, Function<Long, String> deleter) {
        BatchResult result = new BatchResult();
        for (Long id : ids) {
            try {
                String reason = deleter.apply(id);
                if (reason == null) {
                    result.success++;
                } else {
                    result.addFailure(id, reason);
                }
            } catch (RuntimeException ex) {
                result.addFailure(id, ex.getMessage() == null ? "操作失败" : ex.getMessage());
            }
        }
        return result;
    }

    public void addFailure(Long id, String reason) {
        fail++;
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("reason", reason);
        failures.add(item);
    }

    public int getSuccess() {
        return success;
    }

    public int getFail() {
        return fail;
    }

    public List<Map<String, Object>> getFailures() {
        return failures;
    }
}
