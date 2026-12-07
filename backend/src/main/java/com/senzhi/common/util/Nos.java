package com.senzhi.common.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 业务编号生成：前缀 + 时间 + 序列，如 QT261207103045001。
 */
public final class Nos {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyMMddHHmmss");
    private static final AtomicLong SEQ = new AtomicLong();

    private Nos() {
    }

    public static String next(String prefix) {
        long seq = SEQ.updateAndGet(v -> v >= 999 ? 1 : v + 1);
        return prefix + LocalDateTime.now().format(FMT) + String.format("%03d", seq);
    }
}
