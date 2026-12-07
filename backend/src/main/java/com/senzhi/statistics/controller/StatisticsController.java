package com.senzhi.statistics.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.statistics.service.StatisticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * 统计分析接口（/api/statistics）。仅超级管理员、系统管理员、单位管理者可用，
 * 其中单位管理者只能看到本单位的数据，权限与数据范围在服务层校验。
 */
@RestController
@RequestMapping("/api/statistics")
public class StatisticsController {

    /** CSV 文件的 UTF-8 BOM，保证 Excel 直接打开不乱码 */
    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StatisticsService service;

    public StatisticsController(StatisticsService service) {
        this.service = service;
    }

    // ---------------- 概览与图表 ----------------

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview(HttpServletRequest request) {
        return ApiResponse.success(service.overview(request));
    }

    /** days：统计最近多少天，默认 30，范围 1-365 */
    @GetMapping("/trend")
    public ApiResponse<List<Map<String, Object>>> trend(@RequestParam(required = false) Integer days) {
        return ApiResponse.success(service.trend(days));
    }

    /** limit：排行条数，默认 10 */
    @GetMapping("/species-top")
    public ApiResponse<List<Map<String, Object>>> speciesTop(@RequestParam(required = false) Integer limit) {
        return ApiResponse.success(service.speciesTop(limit));
    }

    @GetMapping("/sample-stats")
    public ApiResponse<Map<String, Object>> sampleStats() {
        return ApiResponse.success(service.sampleStats());
    }

    /** 观察记录按作业区、行政区的分布；坐标为区域中心点 */
    @GetMapping("/geo-dist")
    public ApiResponse<Map<String, Object>> geoDist(HttpServletRequest request) {
        return ApiResponse.success(service.geoDist(request));
    }

    // ---------------- 明细列表（分页） ----------------

    @GetMapping("/users")
    public ApiResponse<PageResult<Map<String, Object>>> users(HttpServletRequest request) {
        return ApiResponse.success(service.users(request));
    }

    @GetMapping("/experts")
    public ApiResponse<PageResult<Map<String, Object>>> experts(HttpServletRequest request) {
        return ApiResponse.success(service.experts(request));
    }

    @GetMapping("/tasks")
    public ApiResponse<PageResult<Map<String, Object>>> tasks(HttpServletRequest request) {
        return ApiResponse.success(service.tasks(request));
    }

    @GetMapping("/areas")
    public ApiResponse<PageResult<Map<String, Object>>> areas(HttpServletRequest request) {
        return ApiResponse.success(service.areas(request));
    }

    // ---------------- 导出 ----------------

    /**
     * 导出 CSV：dataset 为 observations/samples/species/users/experts/tasks/areas，
     * 其他值返回 400。沿用列表的关键词与筛选条件。
     */
    @GetMapping("/export")
    public void export(@RequestParam String dataset, HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        StatisticsService.CsvFile file = service.export(dataset, request);
        String ascii = "statistics-" + dataset + ".csv";
        response.setContentType("text/csv;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''"
                + URLEncoder.encode(file.getFilename() + ".csv", "UTF-8").replace("+", "%20"));

        OutputStream out = response.getOutputStream();
        out.write(BOM);
        Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write(csvLine(file.getHeaders()));
        for (List<Object> row : file.getRows()) {
            writer.write(csvLine(row));
        }
        writer.flush();
        out.flush();
    }

    /** 一行 CSV：空值输出空字段，其余转为文本 */
    private static String csvLine(List<?> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            Object value = cells.get(i);
            sb.append(value == null ? "" : csvCell(text(value)));
        }
        return sb.append('\n').toString();
    }

    /** 含逗号、引号、换行的字段加引号，引号写成两个；以公式符号开头的文本前置单引号，防止表格软件当作公式执行 */
    private static String csvCell(String text) {
        String safe = text;
        if (!text.isEmpty() && "=+@".indexOf(text.charAt(0)) >= 0) {
            safe = "'" + text;
        }
        if (safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0 || safe.indexOf('\n') >= 0
                || safe.indexOf('\r') >= 0) {
            safe = '"' + safe.replace("\"", "\"\"") + '"';
        }
        return safe;
    }

    /** 查询结果中的日期、数字统一转成文本，日期格式与页面一致 */
    private static String text(Object value) {
        if (value instanceof java.sql.Date d) {
            return d.toLocalDate().format(DATE);
        }
        if (value instanceof Date d) {
            return new Timestamp(d.getTime()).toLocalDateTime().format(TIME);
        }
        if (value instanceof LocalDate d) {
            return d.format(DATE);
        }
        if (value instanceof java.time.temporal.TemporalAccessor t) {
            return TIME.format(t);
        }
        return String.valueOf(value);
    }
}
