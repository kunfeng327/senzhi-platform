package com.senzhi.statistics.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.GeoUtil;
import com.senzhi.common.util.Queries;
import com.senzhi.statistics.mapper.StatisticsMapper;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletRequest;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 统计分析：概览卡片、近 N 天趋势、物种与地理分布、用户/专家/任务/作业区工作量及 CSV 导出。
 * 所有数字均由 SQL 聚合得出；超级管理员与系统管理员统计全平台，单位管理者仅统计本单位。
 */
@Service
public class StatisticsService {

    /** 趋势默认天数与上限 */
    private static final int DEFAULT_DAYS = 30;
    private static final int MAX_DAYS = 365;

    /** 物种排行默认条数与上限 */
    private static final int DEFAULT_TOP = 10;
    private static final int MAX_TOP = 100;

    /** 导出时一次取出的最大行数 */
    private static final int EXPORT_LIMIT = 100000;

    /** 单位管理者未设置所属单位时的范围值：查不到任何数据 */
    private static final long NO_ORG = -1L;

    /** 用户贡献列表允许排序的列，排序字段只能取自此集合，不能由前端任意拼接 */
    private static final Set<String> USER_SORT_COLUMNS = Set.of(
            "u.id", "u.created_at", "observation_count", "sample_count", "post_count",
            "question_count", "task_count");

    /** 趋势图的数据序列：键与 dailyTrend 返回的 kind 对应 */
    private static final List<String> TREND_SERIES = List.of("observation", "sample", "post", "task");

    /** 估算面积用的度与米换算（等距圆柱投影） */
    private static final double METERS_PER_DEGREE_LAT = 110540.0;
    private static final double METERS_PER_DEGREE_LNG = 111320.0;

    private final StatisticsMapper mapper;

    public StatisticsService(StatisticsMapper mapper) {
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------
    // 权限与数据范围
    // ------------------------------------------------------------------

    /** 仅超级管理员、系统管理员、单位管理者可查看统计，其余角色 403 */
    private LoginUser requireStatUser() {
        LoginUser me = Current.require();
        if (!me.isAdmin() && !me.isOrgManager()) {
            throw BizException.forbidden("仅系统管理员和单位管理者可查看统计数据");
        }
        return me;
    }

    /**
     * 带数据范围的查询参数。管理员 orgId 为 null（全平台）；
     * 单位管理者为本单位，未设置单位时取 -1，使其查不到任何数据。
     */
    private Map<String, Object> scopedParams(LoginUser me) {
        Map<String, Object> p = new HashMap<>();
        p.put("orgId", me.isAdmin() ? null : (me.getOrgId() == null ? NO_ORG : me.getOrgId()));
        return p;
    }

    /** 请求参数 + 数据范围 */
    private Map<String, Object> scopedParams(HttpServletRequest request, LoginUser me) {
        Map<String, Object> p = Queries.params(request);
        p.put("orgId", me.isAdmin() ? null : (me.getOrgId() == null ? NO_ORG : me.getOrgId()));
        return p;
    }

    private static long num(Map<String, Object> row, String key) {
        Object v = row.get(key);
        return v instanceof Number n ? n.longValue() : 0L;
    }

    /** 按 keyCol 分组的结果累加到 target；target 中预先放入的键保证无数据的项也显示 0 */
    private static void addAll(Map<String, Long> target, List<Map<String, Object>> rows, String keyCol) {
        for (Map<String, Object> row : rows) {
            target.merge(String.valueOf(row.get(keyCol)), num(row, "cnt"), Long::sum);
        }
    }

    private static long sum(Map<String, Long> counts) {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }

    // ------------------------------------------------------------------
    // 概览卡片
    // ------------------------------------------------------------------

    public Map<String, Object> overview(HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scope", me.isAdmin() ? "ALL" : "ORG");
        out.put("orgId", me.getOrgId());

        // 物种：动物 / 植物 / 其他（图鉴为全平台公共知识，不按单位划分）
        Map<String, Long> species = new LinkedHashMap<>();
        species.put("ANIMAL", 0L);
        species.put("PLANT", 0L);
        species.put("OTHER", 0L);
        addAll(species, mapper.speciesByCategory(), "category");
        out.put("speciesTotal", sum(species));
        out.put("speciesByCategory", species);

        // 样本：图片 / 音频
        Map<String, Long> media = new LinkedHashMap<>();
        media.put("IMAGE", 0L);
        media.put("AUDIO", 0L);
        addAll(media, mapper.sampleByMedia(p), "media_type");
        out.put("sampleTotal", sum(media));
        out.put("sampleByMedia", media);

        // 观察记录：按状态
        Map<String, Long> obsStatus = new LinkedHashMap<>();
        for (String s : List.of("DRAFT", "SUBMITTED", "NEED_FIX", "APPROVED")) {
            obsStatus.put(s, 0L);
        }
        addAll(obsStatus, mapper.observationByStatus(p), "status");
        out.put("observationTotal", sum(obsStatus));
        out.put("observationByStatus", obsStatus);

        // 用户：按角色；同一用户身兼多个角色时在每个角色下各计一次，总人数另行去重
        List<Map<String, Object>> byRole = mapper.userByRole(p);
        Map<String, Object> users = new LinkedHashMap<>();
        users.put("total", mapper.countUsers(scopedParams(me)));
        users.put("byRole", byRole);
        out.put("users", users);

        // 帖子：按状态
        Map<String, Long> postStatus = new LinkedHashMap<>();
        for (String s : List.of("DRAFT", "PENDING", "PUBLISHED", "REJECTED", "OFFLINE")) {
            postStatus.put(s, 0L);
        }
        addAll(postStatus, mapper.postByStatus(p), "status");
        out.put("postTotal", sum(postStatus));
        out.put("postByStatus", postStatus);

        // 专家问题
        out.put("questionTotal", mapper.countQuestions(p));

        // 调查任务：按状态
        Map<String, Long> taskStatus = new LinkedHashMap<>();
        for (String s : List.of("DRAFT", "WAIT_ACCEPT", "WAIT_START", "IN_PROGRESS",
                "WAIT_ACCEPTANCE", "NEED_FIX", "COMPLETED", "CANCELLED")) {
            taskStatus.put(s, 0L);
        }
        addAll(taskStatus, mapper.taskByStatus(p), "status");
        out.put("taskTotal", sum(taskStatus));
        out.put("taskByStatus", taskStatus);

        // 待复核：申请专家复核的观察记录 + 识别任务
        long obsReview = 0;
        long identifyReview = 0;
        for (Map<String, Object> row : mapper.pendingReview(p)) {
            if ("OBSERVATION".equals(row.get("kind"))) {
                obsReview = num(row, "cnt");
            } else {
                identifyReview = num(row, "cnt");
            }
        }
        Map<String, Object> review = new LinkedHashMap<>();
        review.put("observation", obsReview);
        review.put("identifyTask", identifyReview);
        review.put("total", obsReview + identifyReview);
        out.put("pendingReview", review);

        // 待审核：新投稿 + 公开后修改待重新审核
        long newPost = 0;
        long editedPost = 0;
        for (Map<String, Object> row : mapper.pendingAudit(p)) {
            if ("NEW_POST".equals(row.get("kind"))) {
                newPost = num(row, "cnt");
            } else {
                editedPost = num(row, "cnt");
            }
        }
        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("newPost", newPost);
        audit.put("editedPost", editedPost);
        audit.put("total", newPost + editedPost);
        out.put("pendingAudit", audit);

        return out;
    }

    // ------------------------------------------------------------------
    // 趋势
    // ------------------------------------------------------------------

    /** 近 N 天每日新增观察记录、样本、帖子、任务；没有数据的日期补 0 */
    public List<Map<String, Object>> trend(Integer days) {
        LoginUser me = requireStatUser();
        int n = days == null ? DEFAULT_DAYS : days;
        if (n < 1 || n > MAX_DAYS) {
            throw BizException.badRequest("天数须在 1 至 " + MAX_DAYS + " 之间");
        }
        Map<String, Object> p = scopedParams(me);
        LocalDate start = LocalDate.now().minusDays(n - 1L);
        p.put("from", start.atStartOfDay());

        Map<String, Map<String, Long>> byDay = new HashMap<>();
        for (Map<String, Object> row : mapper.dailyTrend(p)) {
            byDay.computeIfAbsent(String.valueOf(row.get("day")), k -> new HashMap<>())
                    .merge(String.valueOf(row.get("kind")), num(row, "cnt"), Long::sum);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String day = start.plusDays(i).toString();
            Map<String, Long> counts = byDay.getOrDefault(day, Map.of());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("day", day);
            for (String series : TREND_SERIES) {
                item.put(series, counts.getOrDefault(series, 0L));
            }
            out.add(item);
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 分布
    // ------------------------------------------------------------------

    /** 观察记录最多的物种排行 */
    public List<Map<String, Object>> speciesTop(Integer limit) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(me);
        p.put("limit", limit == null ? DEFAULT_TOP : Math.max(1, Math.min(limit, MAX_TOP)));
        return mapper.speciesTop(p);
    }

    /** 样本按物种类别（未鉴定的单列）与媒体类型的分布，无数据的项为 0 */
    public Map<String, Object> sampleStats() {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(me);
        Map<String, Long> byCategory = new LinkedHashMap<>();
        byCategory.put("ANIMAL", 0L);
        byCategory.put("PLANT", 0L);
        byCategory.put("UNIDENTIFIED", 0L);
        Map<String, Long> byMedia = new LinkedHashMap<>();
        byMedia.put("IMAGE", 0L);
        byMedia.put("AUDIO", 0L);
        for (Map<String, Object> row : mapper.sampleByCategory(p)) {
            byCategory.merge(String.valueOf(row.get("category")), num(row, "cnt"), Long::sum);
            byMedia.merge(String.valueOf(row.get("media_type")), num(row, "cnt"), Long::sum);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("byCategory", named(byCategory));
        out.put("byMedia", named(byMedia));
        return out;
    }

    /** {编码: 数量} 转成图表使用的 [{name, value}] */
    private static List<Map<String, Object>> named(Map<String, Long> counts) {
        List<Map<String, Object>> out = new ArrayList<>();
        counts.forEach((name, value) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", name);
            item.put("value", value);
            out.add(item);
        });
        return out;
    }

    /**
     * 观察记录按作业区、行政区的分布。
     * 坐标只取作业区中心点（行政区取区内作业区中心的平均位置），不返回观察记录的实测位置。
     */
    public Map<String, Object> geoDist(HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("byArea", mapper.geoByArea(p));
        out.put("byRegion", mapper.geoByRegion(p));
        out.put("unassigned", mapper.countGeoUnassigned(p));
        return out;
    }

    // ------------------------------------------------------------------
    // 明细列表
    // ------------------------------------------------------------------

    /** 用户贡献：每个用户的观察、样本、发帖、提问、任务数 */
    public PageResult<Map<String, Object>> users(HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);
        // 各项数量从多到少排，注册时间从新到旧排
        String sort = request.getParameter("sort");
        p.put("orderBy", USER_SORT_COLUMNS.contains(sort) ? sort : "u.id");
        p.put("orderDir", "u.id".equals(sort) ? "ASC" : "DESC");
        return PageResult.of(p, () -> mapper.countUsers(p), page -> mapper.pageUsers(p));
    }

    /** 专家工作量：已答复问题、复核、处理中数量及平均处理时长（小时） */
    public PageResult<Map<String, Object>> experts(HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);
        p.put("expertCode", LoginUser.EXPERT);
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> mapper.countExperts(p), page -> decorateExperts(mapper.pageExperts(p)));
        return result;
    }

    /**
     * 平均处理时长 = （问答处理分钟数 + 复核处理分钟数）/ 60 / 已处理件数。
     * 问答按提问到首次答复计时，复核按目标记录创建到给出结论计时；没有处理记录时为空。
     */
    private List<Map<String, Object>> decorateExperts(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            long done = num(row, "answered_count") + num(row, "review_count");
            long minutes = num(row, "answer_minutes") + num(row, "review_minutes");
            row.remove("answer_minutes");
            row.remove("review_minutes");
            row.put("avg_hours", done == 0 ? null
                    : java.math.BigDecimal.valueOf(minutes / 60.0).setScale(1, RoundingMode.HALF_UP));
        }
        return rows;
    }

    /** 任务工作量：点位、打卡、成果与验收通过率 */
    public PageResult<Map<String, Object>> tasks(HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);
        return PageResult.of(p, () -> mapper.countTasks(p), page -> decorateTasks(mapper.pageTasks(p)));
    }

    /** 通过率 = 通过次数 /（通过 + 退回）；尚无验收记录时为空 */
    private List<Map<String, Object>> decorateTasks(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            long pass = num(row, "pass_count");
            long concluded = pass + num(row, "return_count");
            row.put("pass_rate", concluded == 0 ? null
                    : java.math.BigDecimal.valueOf(pass * 100.0 / concluded).setScale(1, RoundingMode.HALF_UP));
        }
        return rows;
    }

    /** 作业区统计：面积由边界估算，另含分区、任务、观察、样本数 */
    public PageResult<Map<String, Object>> areas(HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);
        return PageResult.of(p, () -> mapper.countAreas(p), page -> decorateAreas(mapper.pageAreas(p)));
    }

    /** 面积估算后移除边界 JSON，列表与导出都不再携带大段坐标 */
    private List<Map<String, Object>> decorateAreas(List<Map<String, Object>> rows) {
        for (Map<String, Object> row : rows) {
            Object boundary = row.remove("boundary");
            Double area = boundary == null ? null : estimateAreaKm2(String.valueOf(boundary));
            row.put("area_km2", area == null ? null
                    : java.math.BigDecimal.valueOf(area).setScale(4, RoundingMode.HALF_UP));
        }
        return rows;
    }

    /**
     * 按边界估算面积（平方千米）：矩形按两角点，圆按半径，多边形按等距圆柱投影后的鞋带公式。
     * 结果为近似值，仅用于统计展示。
     */
    private Double estimateAreaKm2(String boundary) {
        try {
            GeoUtil.Boundary b = GeoUtil.parseBoundary(boundary);
            if (b.isEmpty()) {
                return null;
            }
            if (GeoUtil.CIRCLE.equals(b.type)) {
                return Math.PI * b.radius * b.radius / 1_000_000.0;
            }
            double kx = METERS_PER_DEGREE_LNG * Math.cos(Math.toRadians(b.center()[1]));
            double ky = METERS_PER_DEGREE_LAT;
            List<double[]> pts = b.points;
            if (GeoUtil.RECT.equals(b.type)) {
                double[] a = pts.get(0);
                double[] c = pts.get(pts.size() - 1);
                return Math.abs((c[0] - a[0]) * kx * (c[1] - a[1]) * ky) / 1_000_000.0;
            }
            double twice = 0;
            for (int i = 0; i < pts.size(); i++) {
                double[] a = pts.get(i);
                double[] c = pts.get((i + 1) % pts.size());
                twice += (a[0] * kx) * (c[1] * ky) - (c[0] * kx) * (a[1] * ky);
            }
            return Math.abs(twice) / 2 / 1_000_000.0;
        } catch (RuntimeException ex) {
            // 历史边界数据格式异常时面积留空，不影响其他统计项
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 导出
    // ------------------------------------------------------------------

    /** 导出的 CSV 内容：表头与数据行，由控制器写成文件 */
    public static class CsvFile {
        private final String filename;
        private final List<String> headers;
        private final List<List<Object>> rows;

        public CsvFile(String filename, List<String> headers, List<List<Object>> rows) {
            this.filename = filename;
            this.headers = headers;
            this.rows = rows;
        }

        public String getFilename() {
            return filename;
        }

        public List<String> getHeaders() {
            return headers;
        }

        public List<List<Object>> getRows() {
            return rows;
        }
    }

    /** 一种导出数据集：文件名、表头、取列、取数 */
    private record ExportSpec(String filename, List<String> headers, List<String> keys,
                              Function<Map<String, Object>, List<Map<String, Object>>> loader) {
    }

    /** 各数据集定义；字段与页面上对应的列表（卡片明细）一致 */
    private Map<String, ExportSpec> exportSpecs() {
        Map<String, ExportSpec> specs = new LinkedHashMap<>();
        specs.put("observations", new ExportSpec("观察记录统计",
                List.of("编号", "观察记录号", "物种", "暂定名", "状态", "数量", "观察日期", "作业区", "记录人",
                        "位置来源", "公开范围", "创建时间"),
                List.of("id", "observe_no", "species_name", "tentative_name", "status", "quantity",
                        "observe_date", "area_name", "user_name", "location_source", "public_scope",
                        "created_at"),
                mapper::exportObservations));
        specs.put("samples", new ExportSpec("样本统计",
                List.of("编号", "样本号", "物种", "媒体类型", "作业区", "录入人", "来源", "审核状态", "创建时间"),
                List.of("id", "sample_no", "species_name", "media_type", "area_name", "creator_name",
                        "source", "review_status", "created_at"),
                mapper::exportSamples));
        specs.put("species", new ExportSpec("物种统计",
                List.of("编号", "物种编号", "中文名", "学名", "类别", "状态", "保护等级",
                        "观察记录数", "图片样本数", "音频样本数"),
                List.of("id", "species_no", "name", "scientific_name", "category", "status",
                        "protection_level", "observation_count", "image_count", "audio_count"),
                mapper::exportSpecies));
        specs.put("users", new ExportSpec("用户贡献统计",
                List.of("编号", "用户名", "姓名", "单位", "角色", "观察数", "样本数", "发帖数", "提问数", "任务数",
                        "注册时间"),
                List.of("id", "username", "real_name", "org_name", "role_names", "observation_count",
                        "sample_count", "post_count", "question_count", "task_count", "created_at"),
                p -> {
                    p.put("orderBy", "u.id");
                    p.put("orderDir", "ASC");
                    return mapper.pageUsers(p);
                }));
        specs.put("experts", new ExportSpec("专家工作量统计",
                List.of("编号", "用户名", "姓名", "单位", "专业方向", "已答复问题数", "复核数", "处理中问题数",
                        "平均处理时长(小时)"),
                List.of("id", "username", "real_name", "org_name", "direction", "answered_count",
                        "review_count", "processing_count", "avg_hours"),
                p -> {
                    p.put("expertCode", LoginUser.EXPERT);
                    return decorateExperts(mapper.pageExperts(p));
                }));
        specs.put("tasks", new ExportSpec("任务工作量统计",
                List.of("编号", "任务号", "任务目标", "单位", "作业区", "负责人", "执行人", "状态", "点位数",
                        "打卡数", "成果数", "通过率(%)"),
                List.of("id", "task_no", "goal", "org_name", "area_name", "leader_name", "executor_name",
                        "status", "point_count", "visit_count", "result_count", "pass_rate"),
                p -> decorateTasks(mapper.pageTasks(p))));
        specs.put("areas", new ExportSpec("作业区统计",
                List.of("编号", "作业区编号", "名称", "单位", "行政区", "面积估算(km2)", "分区数", "任务数",
                        "观察数", "样本数"),
                List.of("id", "area_no", "name", "org_name", "region", "area_km2", "zone_count",
                        "task_count", "observation_count", "sample_count"),
                p -> decorateAreas(mapper.pageAreas(p))));
        return specs;
    }

    /** 导出的可用数据集名称，供页面与校验使用 */
    public static final List<String> EXPORT_DATASETS =
            List.of("observations", "samples", "species", "users", "experts", "tasks", "areas");

    /**
     * 按数据集导出 CSV。沿用列表的关键词、筛选条件和数据范围，忽略分页，一次导出全部匹配记录。
     * 观察记录导出不含经纬度。
     */
    @OpLog(value = "导出数据", bizType = "统计")
    public CsvFile export(String dataset, HttpServletRequest request) {
        LoginUser me = requireStatUser();
        Map<String, Object> p = scopedParams(request, me);
        Map<String, ExportSpec> specs = exportSpecs();
        ExportSpec spec = specs.get(dataset);
        if (spec == null) {
            throw BizException.badRequest("不支持的导出数据集：" + dataset);
        }
        p.put("pageNum", 1);
        p.put("pageSize", EXPORT_LIMIT);
        p.put("offset", 0);
        p.put("limit", EXPORT_LIMIT);
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : spec.loader().apply(p)) {
            List<Object> line = new ArrayList<>(spec.keys().size());
            for (String key : spec.keys()) {
                line.add(row.get(key));
            }
            rows.add(line);
        }
        return new CsvFile(spec.filename(), spec.headers(), rows);
    }
}
