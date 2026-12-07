package com.senzhi.task.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.GeoUtil;
import com.senzhi.common.util.JsonUtil;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import com.senzhi.task.entity.FieldTask;
import com.senzhi.task.mapper.TaskMapper;
import com.senzhi.task.mapper.TaskPlanMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 调查任务、计划点位、GPS 到达核验与成果验收。
 *
 * <p>状态流转（field_task.status）：
 * DRAFT 草稿 → WAIT_START 已下发 → IN_PROGRESS 进行中 → WAIT_ACCEPTANCE 待验收 → COMPLETED 已通过；
 * 验收退回 → NEED_FIX 已退回（reject_reason，可修改后重新提交）；CANCELLED 已取消。
 * 旧数据中的 WAIT_ACCEPT（待接收）与 WAIT_START 一样允许执行人开始任务。</p>
 *
 * <p>计划快照：创建、修改作业区/分区、发布时把作业区边界、分区边界与点位写入 task_plan_version，
 * 之后的点位校验与到达核验一律以快照边界为准，作业区边界后续变更不影响已下发任务。</p>
 *
 * <p>任务归属单位取自作业区所属单位；权限在服务端校验：
 * 系统管理员全部可操作，单位管理者管理本单位任务，负责人/执行人为任务参与人。</p>
 */
@Service
public class TaskService {

    public static final String DRAFT = "DRAFT";
    public static final String WAIT_ACCEPT = "WAIT_ACCEPT";
    public static final String WAIT_START = "WAIT_START";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String WAIT_ACCEPTANCE = "WAIT_ACCEPTANCE";
    public static final String NEED_FIX = "NEED_FIX";
    public static final String COMPLETED = "COMPLETED";
    public static final String CANCELLED = "CANCELLED";

    /** 可修改的任务状态 */
    private static final Set<String> EDITABLE = Set.of(DRAFT, NEED_FIX);
    /** 可取消的任务状态：未到终态即可取消 */
    private static final Set<String> CANCELLABLE = Set.of(DRAFT, WAIT_ACCEPT, WAIT_START, IN_PROGRESS,
            WAIT_ACCEPTANCE, NEED_FIX);
    /** 可删除的任务状态 */
    private static final Set<String> DELETABLE = Set.of(DRAFT, CANCELLED, COMPLETED);
    private static final Set<String> EXEC_TYPES = Set.of("GROUND", "DRONE");
    private static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    private static final Set<String> TASK_TYPES = Set.of("SURVEY", "MONITOR", "SPECIAL");
    private static final Set<String> POINT_TYPES = Set.of("VISIT", "TAKEOFF", "LINE");
    private static final Set<String> LOCATION_SOURCES = Set.of("GPS", "MAP", "MANUAL");

    /** 定位精度上限（米）：超过视为无法可靠判定到达 */
    private static final double MAX_ACCURACY = 50;
    /** 默认到达半径（米） */
    private static final int DEFAULT_RADIUS = 50;
    /** 到达半径取值范围（米），与 task_point.arrive_radius 约定一致 */
    private static final int MIN_RADIUS = 30;
    private static final int MAX_RADIUS = 300;
    /** 同一人同一点位的重复打卡判定窗口（分钟） */
    private static final int DUPLICATE_MINUTES = 30;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TaskMapper mapper;
    private final TaskPlanMapper planMapper;
    private final NotificationService notificationService;

    public TaskService(TaskMapper mapper, TaskPlanMapper planMapper, NotificationService notificationService) {
        this.mapper = mapper;
        this.planMapper = planMapper;
        this.notificationService = notificationService;
    }

    // ==================================================================
    // A. 任务
    // ==================================================================

    /**
     * 任务列表。scope=my 为我参与的任务（负责人、执行人或创建人）；
     * 系统管理员看全部，其他用户按本人单位范围（无单位的只看本人为执行人的任务）。
     */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.params(request);
        if (p.get("type") != null && p.get("execType") == null) {
            p.put("execType", p.remove("type"));
        }
        if ("my".equals(request.getParameter("scope"))) {
            p.put("participantId", me.getId());
        }
        p.put("scope", dataScope(me));
        return PageResult.of(p, () -> mapper.count(p), page -> mapper.page(p));
    }

    /** 单位管理者看本单位，有单位的普通成员也看本单位任务，无单位用户只看本人相关的任务 */
    private Scope dataScope(LoginUser me) {
        if (me.isAdmin()) {
            return Scope.all();
        }
        if (me.getOrgId() != null) {
            return new Scope(Scope.ORG, me.getId(), me.getOrgId(), "t.leader_id", "wa.org_id");
        }
        return new Scope(Scope.SELF, me.getId(), null, "t.executor_id", "wa.org_id");
    }

    /** 任务详情：任务、成员、计划点位、核验进度、打卡数、验收记录、计划版本与当前用户可做的操作 */
    public Map<String, Object> detail(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> row = load(id);
        requireVisible(me, row);
        FieldTask task = mapper.selectDetail(id);
        if (task == null) {
            throw BizException.notFound("任务不存在");
        }
        Map<String, Object> out = new LinkedHashMap<>(row);
        // 点位统一成数据库列名（下划线）的 Map，与其余查询结果的约定保持一致
        List<Map<String, Object>> points = new ArrayList<>();
        for (com.senzhi.task.entity.TaskPoint p : task.getPoints()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", p.getId());
            item.put("point_type", p.getPointType());
            item.put("name", p.getName());
            item.put("seq", p.getSeq());
            item.put("longitude", p.getLongitude());
            item.put("latitude", p.getLatitude());
            item.put("line_coords", p.getLineCoords());
            item.put("must_arrive", p.getMustArrive());
            item.put("arrive_radius", p.getArriveRadius());
            item.put("min_photos", p.getMinPhotos());
            item.put("min_audios", p.getMinAudios());
            item.put("note", p.getNote());
            item.put("visit_count", p.getVisitCount());
            item.put("arrived_count", p.getArrivedCount());
            points.add(item);
        }
        out.put("points", points);
        out.put("progress_percent", progressPercent(num(out.get("arrived_points")), num(out.get("planned_points"))));
        Map<String, Object> latest = planMapper.latest(id);
        out.put("plan_versions", planMapper.list(id));
        out.put("snapshot", latest == null ? null : snapshotOf(latest.get("snapshot")));
        out.put("acceptances", mapper.listAcceptances(id));
        out.put("members", members(row));
        out.put("actions", actions(me, row));
        return out;
    }

    /**
     * 新建任务（草稿）。仅系统管理员或本单位管理者；校验作业区存在、启用且边界有效，
     * 分区属于该作业区，项目与作业区同单位，负责人与执行人属于作业区所属单位（管理员可跨单位），
     * 起止时间合法。创建即生成 version=1 的计划快照。
     */
    @OpLog(value = "创建调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        Form form = validateForm(body, null);
        requireManagerOf(me, form.area);

        Map<String, Object> row = form.row;
        row.put("taskNo", Nos.next("FT"));
        row.put("status", DRAFT);
        row.put("planVersion", 1);
        row.put("createdBy", me.getId());
        mapper.insert(row);
        Long id = (Long) row.get("id");
        planMapper.insert(planRow(id, me.getId(), snapshot(mapper.selectById(id), form.extra)));
        return id;
    }

    /**
     * 修改任务：仅 DRAFT / NEED_FIX 可改。作业区、分区或点位有变化时生成新的计划版本快照。
     */
    @OpLog(value = "修改调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireManager(me, task);
        if (!EDITABLE.contains(str(task.get("status")))) {
            throw BizException.conflict("当前任务状态不允许修改，仅草稿或已退回的任务可以修改");
        }
        List<Map<String, Object>> points = mapper.listPoints(id);
        Form form = validateForm(body, points);
        requireManagerOf(me, form.area);

        Map<String, Object> row = form.row;
        row.put("id", id);
        mapper.update(row);
        syncSnapshot(id, me.getId(), form.extra);
    }

    /** 下发任务：DRAFT → WAIT_START。下发前必须有执行人，并通知负责人与执行人。 */
    @OpLog(value = "下发调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void publish(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireManager(me, task);
        if (!DRAFT.equals(str(task.get("status")))) {
            throw BizException.conflict("仅草稿状态的任务可以下发");
        }
        if (task.get("executor_id") == null) {
            throw BizException.badRequest("请先指定执行人再下发任务");
        }
        // 下发时重新取当前边界与点位生成快照，保证已下发任务锁定的是下发时的计划
        syncSnapshot(id, me.getId(), null);
        mapper.updateStatus(id, WAIT_START, null);
        notifyMembers(id, task, me, "任务已下发：" + str(task.get("goal"))
                + "，请开始作业并按计划点位完成到达核验。");
    }

    /** 开始任务：WAIT_START / WAIT_ACCEPT → IN_PROGRESS，由负责人或执行人操作。 */
    @OpLog(value = "开始调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void start(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireMember(me, task);
        String status = str(task.get("status"));
        if (!WAIT_START.equals(status) && !WAIT_ACCEPT.equals(status)) {
            throw BizException.conflict("仅已下发的任务可以开始，当前状态不允许");
        }
        mapper.updateStatus(id, IN_PROGRESS, null);
    }

    /**
     * 提交验收：IN_PROGRESS / NEED_FIX → WAIT_ACCEPTANCE。
     * 至少要有一条到达核验成功的打卡记录作为成果依据，否则不予提交。
     */
    @OpLog(value = "提交任务验收", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void submit(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireMember(me, task);
        String status = str(task.get("status"));
        if (!IN_PROGRESS.equals(status) && !NEED_FIX.equals(status)) {
            throw BizException.conflict("仅进行中或已退回的任务可以提交验收");
        }
        if (num(task.get("arrived_points")) <= 0) {
            throw BizException.conflict("请先完成至少一个计划点位的到达核验，再提交验收");
        }
        mapper.updateStatus(id, WAIT_ACCEPTANCE, null);
        mapper.updateRejectReason(id, null);
        // 提交验收通知任务创建人（通常是下发任务的管理者）；本人提交的不重复通知
        Long creator = idOf(task.get("created_by"));
        if (creator != null && !creator.equals(me.getId())) {
            notificationService.send(creator, me.getId(), "TASK", id,
                    "任务「" + str(task.get("goal")) + "」已提交验收，请及时处理。");
        }
    }

    /** 取消任务：管理者或系统管理员；任务未到终态（未通过、未取消）时可取消，须填写原因。 */
    @OpLog(value = "取消调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireManager(me, task);
        if (!CANCELLABLE.contains(str(task.get("status")))) {
            throw BizException.conflict("任务已结束，不能再取消");
        }
        String reason = Queries.require(body == null ? null : str(body.get("reason")), "取消原因");
        if (reason.length() > 500) {
            throw BizException.badRequest("取消原因不能超过500个字符");
        }
        mapper.updateStatus(id, CANCELLED, null);
        mapper.updateRejectReason(id, null);
        mapper.updateCancelReason(id, reason);
        notifyMembers(id, task, me, "任务「" + str(task.get("goal")) + "」已取消，原因：" + reason);
    }

    /** 删除任务：仅 DRAFT / CANCELLED / COMPLETED 可删，逻辑删除，保留打卡与验收记录 */
    @OpLog(value = "删除调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireManager(me, task);
        if (!DELETABLE.contains(str(task.get("status")))) {
            throw BizException.conflict("仅草稿、已取消或已通过的任务可以删除，进行中的任务请先取消");
        }
        mapper.logicDelete(id);
    }

    /** 批量删除：逐项校验角色、归属与状态，失败项给出原因 */
    @OpLog(value = "批量删除调查任务", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDelete(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw BizException.badRequest("请选择要删除的任务");
        }
        return BatchResult.run(ids, id -> {
            if (id == null) {
                return "编号无效";
            }
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    /**
     * 维护执行人：覆盖式设置。当前数据模型一个任务只有一名执行人，
     * 传多个时拒绝并说明；传空数组表示清空。任务未开始或被退回时才允许更换。
     */
    @OpLog(value = "设置任务执行人", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void saveMembers(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireManager(me, task);
        String status = str(task.get("status"));
        if (!EDITABLE.contains(status) && !WAIT_START.equals(status) && !WAIT_ACCEPT.equals(status)) {
            throw BizException.conflict("任务进行中或已提交验收，不能再更换执行人");
        }
        List<?> userIds = body == null || body.get("userIds") == null ? List.of()
                : (List<?>) body.get("userIds");
        if (userIds.size() > 1) {
            throw BizException.badRequest("一个任务只能指定一名执行人，请只选择一人");
        }
        Long executorId = userIds.isEmpty() ? null : longOf(userIds.get(0), "执行人");
        Map<String, Object> area = mapper.selectArea(longOf(task.get("area_id"), "作业区"));
        if (executorId != null) {
            checkUser(executorId, "执行人", area, me);
        }
        mapper.updateExecutor(id, executorId);
        if (executorId != null) {
            notificationService.send(executorId, me.getId(), "TASK", id,
                    "您被指定为任务「" + str(task.get("goal")) + "」的执行人。");
        }
    }

    // ==================================================================
    // B. 计划点位与 GPS 到达核验
    // ==================================================================

    /**
     * 添加计划点位：管理者或负责人。坐标必须落在任务计划范围内
     * （快照中的作业区边界；任务指定了分区时还须在该分区内），否则 400。
     */
    @OpLog(value = "添加计划点位", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addPoint(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requirePointManager(me, task);
        requireOpen(task);
        String name = Queries.require(str(body.get("name")), "点位名称");
        if (name.length() > 32) {
            throw BizException.badRequest("点位名称不能超过32个字符");
        }
        String type = str(body.getOrDefault("pointType", "VISIT")).toUpperCase(Locale.ROOT);
        if (!POINT_TYPES.contains(type)) {
            throw BizException.badRequest("点位类型只能是 VISIT、TAKEOFF 或 LINE");
        }
        Plan plan = plan(id, task);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", id);
        row.put("pointType", type);
        row.put("name", name);
        row.put("seq", mapper.maxSeq(id) + 1);
        row.put("arriveRadius", radiusOf(body.get("radiusM")));
        row.put("mustArrive", "LINE".equals(type) ? 0 : intOf(body.get("mustArrive"), 1, "是否必到"));
        row.put("minPhotos", intOf(body.get("minPhotos"), "LINE".equals(type) ? 0 : 1, "最少照片数"));
        row.put("minAudios", intOf(body.get("minAudios"), 0, "最少音频数"));
        row.put("note", Queries.optional(str(body.get("note")), 255, "备注"));

        Double lng = coord(body.get("longitude"), "经度", true);
        Double lat = coord(body.get("latitude"), "纬度", true);
        if (lng != null && lat != null) {
            GeoUtil.checkCoord(lng, lat);
            if (!plan.contains(lng, lat)) {
                throw BizException.badRequest("点位坐标不在任务计划范围内（" + plan.describe() + "）");
            }
        } else if ((lng == null) != (lat == null)) {
            throw BizException.badRequest("经度与纬度须同时填写");
        } else if (!"LINE".equals(type)) {
            throw BizException.badRequest("请填写点位坐标");
        }
        row.put("longitude", lng);
        row.put("latitude", lat);
        row.put("lineCoords", lineCoords(body.get("lineCoords"), plan));
        mapper.insertPoint(row);
        return mapper.selectPoint((Long) row.get("id"));
    }

    /** 修改计划点位：校验规则与新增一致，不能把点位移出任务计划范围 */
    @OpLog(value = "修改计划点位", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void updatePoint(Long pointId, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> point = loadPoint(pointId);
        Map<String, Object> task = load(longOf(point.get("task_id"), "任务"));
        requirePointManager(me, task);
        requireOpen(task);
        String name = Queries.require(str(body.get("name")), "点位名称");
        if (name.length() > 32) {
            throw BizException.badRequest("点位名称不能超过32个字符");
        }
        String type = str(body.getOrDefault("pointType", point.get("point_type"))).toUpperCase(Locale.ROOT);
        if (!POINT_TYPES.contains(type)) {
            throw BizException.badRequest("点位类型只能是 VISIT、TAKEOFF 或 LINE");
        }
        Plan plan = plan(longOf(point.get("task_id"), "任务"), task);
        Double lng = coord(body.get("longitude"), "经度", true);
        Double lat = coord(body.get("latitude"), "纬度", true);
        if (lng == null || lat == null) {
            // 未传坐标时保留原坐标
            lng = dbl(point.get("longitude"));
            lat = dbl(point.get("latitude"));
        }
        if (lng != null && lat != null) {
            GeoUtil.checkCoord(lng, lat);
            if (!plan.contains(lng, lat)) {
                throw BizException.badRequest("点位坐标不在任务计划范围内（" + plan.describe() + "）");
            }
        } else if ((lng == null) != (lat == null)) {
            throw BizException.badRequest("经度与纬度须同时填写");
        } else if (!"LINE".equals(type)) {
            throw BizException.badRequest("请填写点位坐标");
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", pointId);
        row.put("pointType", type);
        row.put("name", name);
        row.put("longitude", lng);
        row.put("latitude", lat);
        row.put("lineCoords", body.get("lineCoords") == null ? point.get("line_coords")
                : lineCoords(body.get("lineCoords"), plan));
        row.put("mustArrive", "LINE".equals(type) ? 0 : intOf(body.get("mustArrive"), 1, "是否必到"));
        row.put("arriveRadius", radiusOf(body.get("radiusM") == null ? point.get("arrive_radius")
                : body.get("radiusM")));
        row.put("minPhotos", intOf(body.get("minPhotos"), 1, "最少照片数"));
        row.put("minAudios", intOf(body.get("minAudios"), 0, "最少音频数"));
        row.put("note", Queries.optional(str(body.get("note")), 255, "备注"));
        mapper.updatePoint(row);
    }

    /** 删除计划点位：已有打卡记录的点位不能删，保证核验记录可追溯 */
    @OpLog(value = "删除计划点位", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void deletePoint(Long pointId) {
        LoginUser me = Current.require();
        Map<String, Object> point = loadPoint(pointId);
        Map<String, Object> task = load(longOf(point.get("task_id"), "任务"));
        requirePointManager(me, task);
        if (mapper.countVisits(pointId) > 0) {
            throw BizException.conflict("该点位已有打卡记录，不能删除");
        }
        mapper.logicDeletePoint(pointId);
    }

    /**
     * 到达核验。校验坐标合法、定位精度不超过 50 米、与点位距离不超过到达半径。
     * 距离超出时仍记录一条 OUT_OF_RANGE 的核验记录；同一任务同一人同一点位 30 分钟内重复打卡视为重复。
     * 返回 {result: NORMAL|OUT_OF_RANGE|DUPLICATE, message, record}，由控制器决定是否按 409 返回。
     */
    @OpLog(value = "点位到达核验", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> checkin(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireMember(me, task);
        if (!IN_PROGRESS.equals(str(task.get("status")))) {
            throw BizException.conflict("任务不在进行中，不能打卡");
        }
        Long pointId = Queries.longOf(str(body.get("pointId")), "点位");
        if (pointId == null) {
            throw BizException.badRequest("请选择要核验的点位");
        }
        Map<String, Object> point = mapper.selectPoint(pointId);
        if (point == null || !id.equals(longOf(point.get("task_id"), "任务"))) {
            throw BizException.notFound("点位不存在或不属于该任务");
        }
        Double plng = dbl(point.get("longitude"));
        Double plat = dbl(point.get("latitude"));
        if (plng == null || plat == null) {
            throw BizException.badRequest("该点位没有坐标，不能进行到达核验");
        }
        double lng = coord(body.get("longitude"), "经度", false);
        double lat = coord(body.get("latitude"), "纬度", false);
        GeoUtil.checkCoord(lng, lat);
        Double accuracyObj = dbl(body.get("accuracyM"));
        if (accuracyObj == null) {
            throw BizException.badRequest("请提供定位精度");
        }
        double accuracy = accuracyObj;
        if (accuracy <= 0 || accuracy > 10000) {
            throw BizException.badRequest("定位精度须在 0 至 10000 米之间");
        }
        if (accuracy > MAX_ACCURACY) {
            throw BizException.conflict("定位精度不足（" + (long) accuracy + " 米，需不超过 50 米），请在开阔处重试");
        }

        Date now = new Date();
        Map<String, Object> recent = mapper.selectRecentVisit(id, pointId, me.getId(),
                new Date(now.getTime() - DUPLICATE_MINUTES * 60L * 1000));
        if (recent != null) {
            return result("DUPLICATE", "30 分钟内已在「" + str(point.get("name")) + "」打卡（"
                    + fmt(recent.get("created_at")) + "），本次视为重复打卡", recent);
        }

        double distance = GeoUtil.distance(plng, plat, lng, lat);
        double radius = point.get("arrive_radius") == null ? DEFAULT_RADIUS : dbl(point.get("arrive_radius"));
        boolean arrived = distance <= radius;
        Plan plan = plan(id, task);
        int inScope = plan.contains(lng, lat) ? 1 : 0;

        String source = str(body.getOrDefault("locationSource", "GPS")).toUpperCase(Locale.ROOT);
        if (!LOCATION_SOURCES.contains(source)) {
            throw BizException.badRequest("位置来源只能是 GPS、MAP 或 MANUAL");
        }
        String manualReason = Queries.optional(str(body.get("manualReason")), 255, "补位原因");
        if ("MANUAL".equals(source) && manualReason == null) {
            manualReason = "手工输入坐标";
        }

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", id);
        row.put("pointId", pointId);
        row.put("userId", me.getId());
        row.put("longitude", lng);
        row.put("latitude", lat);
        row.put("accuracyM", accuracy);
        row.put("locatedAt", locatedAt(body.get("locatedAt"), now));
        row.put("locationSource", source);
        row.put("distanceM", Math.round(distance * 10) / 10.0);
        row.put("inScope", inScope);
        row.put("arrived", arrived ? 1 : 0);
        row.put("manualReason", manualReason);
        mapper.insertVisit(row);
        Map<String, Object> record = mapper.selectVisit((Long) row.get("id"));

        if (arrived) {
            return result("NORMAL", "已到达「" + str(point.get("name")) + "」，距点位 "
                    + fmtDistance(distance) + " 米", record);
        }
        return result("OUT_OF_RANGE", "距点位「" + str(point.get("name")) + "」" + fmtDistance(distance)
                + " 米，超出到达半径 " + (long) radius + " 米，未通过到达核验", record);
    }

    /** 单个计划点位（含所属任务状态），任务可见者可查 */
    public Map<String, Object> point(Long pointId) {
        LoginUser me = Current.require();
        Map<String, Object> point = loadPoint(pointId);
        requireVisible(me, load(longOf(point.get("task_id"), "任务")));
        return point;
    }

    /** 打卡记录列表：任务可见者均可查看 */
    public List<Map<String, Object>> visits(Long id) {
        LoginUser me = Current.require();
        requireVisible(me, load(id));
        return mapper.listVisits(id);
    }

    // ==================================================================
    // C. 进度
    // ==================================================================

    /** 核验进度：已到达点位数 / 计划点位数（百分比四舍五入），另带各点位的打卡情况 */
    public Map<String, Object> progress(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireVisible(me, task);
        Map<String, Object> out = new LinkedHashMap<>();
        long planned = num(task.get("planned_points"));
        long arrived = num(task.get("arrived_points"));
        out.put("planned_points", planned);
        out.put("arrived_points", arrived);
        out.put("visit_count", num(task.get("visit_count")));
        out.put("progress_percent", progressPercent(arrived, planned));
        out.put("status", task.get("status"));
        return out;
    }

    private static long progressPercent(long arrived, long planned) {
        // 没有可核验的计划点位时进度记为 0，避免除零
        return planned == 0 ? 0 : Math.round(arrived * 100.0 / planned);
    }

    // ==================================================================
    // D. 成果验收
    // ==================================================================

    /** 待验收列表：系统管理员看全部，单位管理者看本单位 */
    public PageResult<Map<String, Object>> pending(HttpServletRequest request) {
        LoginUser me = Current.require();
        if (!me.isAdmin() && !me.isOrgManager()) {
            throw BizException.forbidden("仅系统管理员或单位管理者可以验收成果");
        }
        Map<String, Object> p = Queries.params(request);
        p.put("status", WAIT_ACCEPTANCE);
        p.put("scope", dataScope(me));
        return PageResult.of(p, () -> mapper.count(p), page -> mapper.page(p));
    }

    /**
     * 成果验收：系统管理员或本单位管理者。ACCEPT → COMPLETED；REJECT → NEED_FIX 并记录退回原因。
     * 通过前必须已有到达核验成功的记录；每次验收写入 acceptance，历史保留。
     */
    @OpLog(value = "成果验收", bizType = "TASK")
    @Transactional(rollbackFor = Exception.class)
    public void accept(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireManager(me, task);
        if (!WAIT_ACCEPTANCE.equals(str(task.get("status")))) {
            throw BizException.conflict("任务不在待验收状态，不能验收");
        }
        String conclusion = Queries.require(str(body == null ? null : body.get("conclusion")), "验收结论")
                .toUpperCase(Locale.ROOT);
        if (!"ACCEPT".equals(conclusion) && !"REJECT".equals(conclusion)) {
            throw BizException.badRequest("验收结论只能是 ACCEPT 或 REJECT");
        }
        String opinion = Queries.optional(str(body == null ? null : body.get("opinion")), 1000, "验收意见");
        if ("REJECT".equals(conclusion) && opinion == null) {
            throw BizException.badRequest("退回任务必须填写验收意见，说明需要补正的内容");
        }
        if ("ACCEPT".equals(conclusion) && num(task.get("arrived_points")) <= 0) {
            throw BizException.conflict("任务没有任何到达核验成功的记录，不能通过验收");
        }
        boolean pass = "ACCEPT".equals(conclusion);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", id);
        row.put("reviewerId", me.getId());
        row.put("conclusion", pass ? "PASS" : "RETURN");
        row.put("opinion", opinion);
        row.put("createdAt", new Date());
        mapper.insertAcceptance(row);
        mapper.updateStatus(id, pass ? COMPLETED : NEED_FIX, null);
        // reject_reason 列长 500，退回意见较长时截断保存，完整意见在 acceptance 记录中
        mapper.updateRejectReason(id, pass ? null
                : opinion.length() > 500 ? opinion.substring(0, 500) : opinion);
        notifyMembers(id, task, me, pass
                ? "任务「" + str(task.get("goal")) + "」验收通过。"
                : "任务「" + str(task.get("goal")) + "」验收被退回：" + opinion);
    }

    /** 验收历史 */
    public List<Map<String, Object>> acceptances(Long id) {
        LoginUser me = Current.require();
        requireVisible(me, load(id));
        return mapper.listAcceptances(id);
    }

    /**
     * 导出任务的打卡明细（CSV，UTF-8 带 BOM，Excel 可直接打开）。
     * 工程未引入 POI，format=xlsx 时同样输出 CSV，文件名后缀为 .csv，并由调用方附带说明。
     */
    @OpLog(value = "导出任务成果", bizType = "TASK")
    public Map<String, Object> exportCsv(Long id, String format) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireVisible(me, task);
        boolean xlsx = "xlsx".equalsIgnoreCase(format == null ? "" : format.trim());
        if (!xlsx && !"csv".equalsIgnoreCase(format == null ? "" : format.trim())) {
            throw BizException.badRequest("format 只能是 csv 或 xlsx");
        }
        StringBuilder sb = new StringBuilder("\uFEFF");
        String lastConclusion = str(task.get("last_conclusion"));
        String conclusion = "PASS".equals(lastConclusion) ? "通过"
                : "RETURN".equals(lastConclusion) ? "退回" : "未验收";
        sb.append("任务编号,任务,点位,点位类型,打卡人,定位时间,经度,纬度,到点位距离(米),定位精度(米),是否在任务范围内,核验结果,验收结论\r\n");
        for (Map<String, Object> v : mapper.listVisits(id)) {
            sb.append(csv(task.get("task_no"))).append(',').append(csv(task.get("goal"))).append(',')
                    .append(csv(v.get("point_name"))).append(',')
                    .append(csv(pointTypeName(str(v.get("point_type"))))).append(',')
                    .append(csv(v.get("user_name"))).append(',').append(csv(fmt(v.get("located_at")))).append(',')
                    .append(csv(v.get("longitude"))).append(',').append(csv(v.get("latitude"))).append(',')
                    .append(csv(v.get("distance_m"))).append(',').append(csv(v.get("accuracy_m"))).append(',')
                    .append(num(v.get("in_scope")) == 1 ? "是" : "否").append(',')
                    .append("NORMAL".equals(str(v.get("result"))) ? "到达" : "超出范围").append(',')
                    .append(conclusion).append("\r\n");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", (xlsx ? "任务成果与打卡明细-" : "任务打卡明细-") + str(task.get("task_no")) + ".csv");
        out.put("content", sb.toString().getBytes(StandardCharsets.UTF_8));
        return out;
    }

    private static String csv(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0
                || text.indexOf('\r') >= 0) {
            return '"' + text.replace("\"", "\"\"") + '"';
        }
        return text;
    }

    private static String pointTypeName(String type) {
        return "TAKEOFF".equals(type) ? "起降点" : "LINE".equals(type) ? "样线" : "走查点";
    }

    /** 工作量统计：每个成员的打卡数、到达成功数与首末打卡时间（没有打卡的参与人也列出） */
    public Map<String, Object> stats(Long id) {
        LoginUser me = Current.require();
        Map<String, Object> task = load(id);
        requireVisible(me, task);
        List<Map<String, Object>> rows = new ArrayList<>();
        Set<Long> seen = new java.util.HashSet<>();
        for (Map<String, Object> r : mapper.visitStats(id)) {
            Map<String, Object> item = new LinkedHashMap<>();
            long userId = longOf(r.get("user_id"), "用户");
            seen.add(userId);
            item.put("user_id", userId);
            item.put("real_name", str(r.get("real_name")));
            item.put("role", roleOf(task, userId));
            item.put("visit_count", num(r.get("visit_count")));
            item.put("arrived_count", num(r.get("arrived_count")));
            item.put("first_time", r.get("first_time"));
            item.put("last_time", r.get("last_time"));
            rows.add(item);
        }
        for (Long userId : new Long[]{idOf(task.get("leader_id")), idOf(task.get("executor_id"))}) {
            if (userId == null || seen.contains(userId)) {
                continue;
            }
            Map<String, Object> user = mapper.selectUser(userId);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("user_id", userId);
            item.put("real_name", user == null ? null : user.get("real_name"));
            item.put("role", roleOf(task, userId));
            item.put("visit_count", 0L);
            item.put("arrived_count", 0L);
            item.put("first_time", null);
            item.put("last_time", null);
            rows.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("task_id", id);
        out.put("planned_points", num(task.get("planned_points")));
        out.put("arrived_points", num(task.get("arrived_points")));
        out.put("progress_percent", progressPercent(num(task.get("arrived_points")), num(task.get("planned_points"))));
        out.put("members", rows);
        return out;
    }

    // ==================================================================
    // 表单校验与数据整理
    // ==================================================================

    /** 表单校验结果：row 为待写入 field_task 的列，extra 为快照中保存的任务类型与说明 */
    private static class Form {
        Map<String, Object> row = new LinkedHashMap<>();
        Map<String, Object> extra = new LinkedHashMap<>();
        Map<String, Object> area;
        GeoUtil.Boundary areaBoundary;
        GeoUtil.Boundary zoneBoundary;
    }

    /**
     * 新增与修改共用的校验。existingPoints 不为空时，已有点位必须仍落在新的计划范围内。
     */
    private Form validateForm(Map<String, Object> body, List<Map<String, Object>> existingPoints) {
        if (body == null) {
            throw BizException.badRequest("请填写任务信息");
        }
        LoginUser me = Current.require();
        Form form = new Form();
        Map<String, Object> row = form.row;

        String goal = Queries.require(str(body.get("title")), "任务名称");
        if (goal.length() > 255) {
            throw BizException.badRequest("任务名称不能超过255个字符");
        }
        row.put("goal", goal);

        // 作业区：必须存在、启用且边界有效
        Long areaId = Queries.longOf(str(body.get("workAreaId")), "作业区");
        if (areaId == null) {
            throw BizException.badRequest("请选择作业区");
        }
        form.area = mapper.selectArea(areaId);
        if (form.area == null) {
            throw BizException.badRequest("作业区不存在");
        }
        if (!"ACTIVE".equals(str(form.area.get("status")))) {
            throw BizException.badRequest("作业区已停用，不能在其上创建任务");
        }
        form.areaBoundary = GeoUtil.parseBoundary(str(form.area.get("boundary")));
        row.put("areaId", areaId);
        Long orgId = longOf(form.area.get("org_id"), "所属单位");

        // 项目：必须与作业区属于同一单位
        Long projectId = Queries.longOf(str(body.get("projectId")), "项目");
        if (projectId == null) {
            throw BizException.badRequest("请选择所属项目");
        }
        Map<String, Object> project = mapper.selectProject(projectId);
        if (project == null) {
            throw BizException.badRequest("项目不存在");
        }
        if ("CLOSED".equals(str(project.get("status")))) {
            throw BizException.badRequest("项目已结项，不能再创建任务");
        }
        if (!orgId.equals(longOf(project.get("org_id"), "所属单位"))) {
            throw BizException.badRequest("项目与作业区不属于同一单位");
        }
        row.put("projectId", projectId);

        // 分区：可空；指定时必须属于该作业区
        Long zoneId = Queries.longOf(str(body.get("zoneId")), "分区");
        if (zoneId != null) {
            Map<String, Object> zone = mapper.selectZone(zoneId);
            if (zone == null || !areaId.equals(longOf(zone.get("area_id"), "作业区"))) {
                throw BizException.badRequest("分区不属于该作业区");
            }
            if (!"ACTIVE".equals(str(zone.get("status")))) {
                throw BizException.badRequest("分区已停用");
            }
            form.zoneBoundary = GeoUtil.parseBoundary(str(zone.get("boundary")));
            row.put("zoneId", zoneId);
            row.put("execScope", "ZONE");
            row.put("taskBoundary", str(zone.get("boundary")));
        } else {
            row.put("zoneId", null);
            row.put("execScope", "WHOLE");
            row.put("taskBoundary", null);
        }

        // 已有点位必须仍在新的计划范围内
        if (existingPoints != null) {
            for (Map<String, Object> p : existingPoints) {
                Double lng = dbl(p.get("longitude"));
                Double lat = dbl(p.get("latitude"));
                if (lng == null || lat == null) {
                    continue;
                }
                boolean ok = form.areaBoundary.contains(lng, lat)
                        && (form.zoneBoundary == null || form.zoneBoundary.contains(lng, lat));
                if (!ok) {
                    throw BizException.badRequest("计划点位「" + str(p.get("name")) + "」不在新的作业区/分区范围内，请先调整该点位");
                }
            }
        }

        // 执行方式与优先级
        String execType = str(body.getOrDefault("execType", "GROUND")).toUpperCase(Locale.ROOT);
        if (!EXEC_TYPES.contains(execType)) {
            throw BizException.badRequest("执行方式只能是 GROUND（地面走查）或 DRONE（无人机巡查）");
        }
        row.put("execType", execType);
        String priority = str(body.getOrDefault("priority", "NORMAL")).toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(priority)) {
            throw BizException.badRequest("优先级只能是 LOW、NORMAL、HIGH 或 URGENT");
        }
        row.put("priority", priority);

        // 目标物种：可空，为空表示调查中确定
        Long speciesId = Queries.longOf(str(body.get("targetSpeciesId")), "目标物种");
        if (speciesId != null && mapper.countSpecies(speciesId) == 0) {
            throw BizException.badRequest("目标物种不存在");
        }
        row.put("targetSpeciesId", speciesId);

        // 负责人必填；执行人可暂不指定（下发前必须指定）。两者须属于作业区所属单位，系统管理员可跨单位
        Long leaderId = Queries.longOf(str(body.get("leaderId")), "负责人");
        if (leaderId == null) {
            throw BizException.badRequest("请选择负责人");
        }
        checkUser(leaderId, "负责人", form.area, me);
        row.put("leaderId", leaderId);
        Long executorId = executorOf(body);
        if (executorId != null) {
            checkUser(executorId, "执行人", form.area, me);
        }
        row.put("executorId", executorId);

        // 起止时间：结束时间不能早于开始时间
        Date start = date(body.get("startDate"), "开始时间");
        Date end = date(body.get("endDate"), "结束时间");
        if (start != null && end != null && end.before(start)) {
            throw BizException.badRequest("结束时间不能早于开始时间");
        }
        row.put("startTime", start);
        row.put("endTime", end);

        row.put("materialRequirement", Queries.optional(str(body.get("requirements")), 500, "作业要求"));

        String type = str(body.getOrDefault("type", "SURVEY")).toUpperCase(Locale.ROOT);
        if (!TASK_TYPES.contains(type)) {
            throw BizException.badRequest("任务类型只能是 SURVEY、MONITOR 或 SPECIAL");
        }
        form.extra.put("type", type);
        form.extra.put("description", Queries.optional(str(body.get("description")), 2000, "任务说明"));
        Integer days = integer(body.get("estimatedDays"), "预计天数");
        if (days != null) {
            if (days < 1 || days > 365) {
                throw BizException.badRequest("预计天数须在 1 至 365 之间");
            }
            form.extra.put("estimatedDays", days);
        }
        return form;
    }

    /** 执行人：优先取 executorId；兼容 memberIds，但当前模型只允许一名执行人 */
    private Long executorOf(Map<String, Object> body) {
        Object raw = body.get("memberIds");
        if (raw instanceof List<?> ids && !ids.isEmpty()) {
            if (ids.size() > 1 || body.get("executorId") != null) {
                throw BizException.badRequest("一个任务只能指定一名执行人，请只选择一人");
            }
            return longOf(ids.get(0), "执行人");
        }
        return Queries.longOf(str(body.get("executorId")), "执行人");
    }

    /** 负责人/执行人必须是启用账号，且属于作业区所属单位；系统管理员可跨单位指派 */
    private void checkUser(Long userId, String label, Map<String, Object> area, LoginUser me) {
        Map<String, Object> user = mapper.selectUser(userId);
        if (user == null) {
            throw BizException.badRequest(label + "不存在");
        }
        if (!"ACTIVE".equals(str(user.get("status")))) {
            throw BizException.badRequest(label + "账号已停用");
        }
        if (me.isAdmin()) {
            return;
        }
        Long orgId = longOf(area.get("org_id"), "所属单位");
        if (me.isOrgManager() && me.getOrgId() != null && !me.getOrgId().equals(orgId)) {
            throw BizException.forbidden("单位管理者只能在本单位的作业区上指派人员");
        }
        if (mapper.countOrgMember(orgId, userId) == 0) {
            throw BizException.badRequest(label + "须属于作业区所属单位");
        }
    }

    private int radiusOf(Object raw) {
        if (raw == null || str(raw).isEmpty()) {
            return DEFAULT_RADIUS;
        }
        int radius = intOf(raw, DEFAULT_RADIUS, "到达半径");
        if (radius < MIN_RADIUS || radius > MAX_RADIUS) {
            throw BizException.badRequest("到达半径须在 " + MIN_RADIUS + " 至 " + MAX_RADIUS + " 米之间");
        }
        return radius;
    }

    private Double coord(Object raw, String label, boolean nullable) {
        if (raw == null || str(raw).isEmpty()) {
            if (nullable) {
                return null;
            }
            throw BizException.badRequest("请填写" + label);
        }
        return dbl(raw);
    }

    /** 样线坐标串：每个顶点都必须在任务计划范围内 */
    private String lineCoords(Object raw, Plan plan) {
        if (raw == null || str(raw).isEmpty()) {
            return null;
        }
        List<List<Number>> pts;
        try {
            pts = JsonUtil.toPoints(raw instanceof String s ? JsonUtil.parseArray(s) : raw);
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("样线坐标格式错误");
        }
        if (pts.size() < 2) {
            throw BizException.badRequest("样线至少需要 2 个顶点");
        }
        for (List<Number> p : pts) {
            double lng = p.get(0).doubleValue();
            double lat = p.get(1).doubleValue();
            GeoUtil.checkCoord(lng, lat);
            if (!plan.contains(lng, lat)) {
                throw BizException.badRequest("样线顶点不在任务计划范围内（" + plan.describe() + "）");
            }
        }
        return JsonUtil.toJson(pts);
    }

    private Date locatedAt(Object raw, Date fallback) {
        if (raw == null || str(raw).isEmpty()) {
            return fallback;
        }
        Date at = date(raw, "定位时间");
        if (at.after(new Date(fallback.getTime() + 5 * 60 * 1000))) {
            throw BizException.badRequest("定位时间不能晚于当前时间");
        }
        return at;
    }

    // ==================================================================
    // 计划快照
    // ==================================================================

    /** 任务计划范围：优先取最新快照锁定的边界，没有快照的草稿取作业区/分区当前边界 */
    private Plan plan(Long taskId, Map<String, Object> task) {
        Plan plan = new Plan();
        Map<String, Object> latest = planMapper.latest(taskId);
        if (latest != null) {
            Map<String, Object> snap = snapshotOf(latest.get("snapshot"));
            plan.area = GeoUtil.parseBoundary(str(snap.get("areaBoundary")));
            Object zone = snap.get("zoneBoundary");
            plan.zone = zone == null || str(zone).isEmpty() ? null : GeoUtil.parseBoundary(str(zone));
            plan.describe = "计划版本 v" + num(latest.get("version")) + " 的边界";
        } else {
            Map<String, Object> area = mapper.selectArea(longOf(task.get("area_id"), "作业区"));
            if (area == null) {
                throw BizException.conflict("任务所属作业区已被删除，无法确定计划范围");
            }
            plan.area = GeoUtil.parseBoundary(str(area.get("boundary")));
            if (task.get("zone_id") != null) {
                Map<String, Object> zone = mapper.selectZone(longOf(task.get("zone_id"), "分区"));
                plan.zone = zone == null ? null : GeoUtil.parseBoundary(str(zone.get("boundary")));
            }
            plan.describe = "作业区当前边界（任务尚未生成计划快照）";
        }
        return plan;
    }

    /** 计划范围：作业区边界；任务指定了分区时还必须位于分区内 */
    private static class Plan {
        GeoUtil.Boundary area;
        GeoUtil.Boundary zone;
        String describe;

        boolean contains(double lng, double lat) {
            return GeoUtil.contains(area, lng, lat) && (zone == null || GeoUtil.contains(zone, lng, lat));
        }

        String describe() {
            return zone == null ? describe : describe + "（含作业分区）";
        }
    }

    /**
     * 按任务当前内容生成快照；与最新一版内容不同才新增版本，并同步 field_task.plan_version。
     * extra 为空时沿用上一版快照中保存的任务类型与说明。
     */
    private void syncSnapshot(Long taskId, Long operatorId, Map<String, Object> extra) {
        Map<String, Object> task = mapper.selectById(taskId);
        Map<String, Object> latest = planMapper.latest(taskId);
        Map<String, Object> kept = extra;
        if (kept == null && latest != null) {
            kept = extrasOf(snapshotOf(latest.get("snapshot")));
        }
        Map<String, Object> fresh = snapshot(task, kept);
        if (latest != null) {
            Map<String, Object> old = snapshotOf(latest.get("snapshot"));
            old.remove("publishedBy");
            old.remove("publishedAt");
            // 两边都经过一次 JSON 往返，消除小数位（DECIMAL 与 Double）带来的表示差异
            if (JsonUtil.toJson(canonical(old)).equals(JsonUtil.toJson(canonical(fresh)))) {
                return;
            }
        }
        planMapper.insert(planRow(taskId, operatorId, fresh));
        mapper.updateStatus(taskId, str(task.get("status")), planMapper.maxVersion(taskId));
    }

    /** JSON 往返：数据库里的 BigDecimal 与解析出的 Double 统一成同一种表示 */
    private static Map<String, Object> canonical(Map<String, Object> snap) {
        return JsonUtil.parseObject(JsonUtil.toJson(snap));
    }

    /** 快照入库行：版本号取当前最大版本加一 */
    private Map<String, Object> planRow(Long taskId, Long operatorId, Map<String, Object> snapshot) {
        Date now = new Date();
        snapshot.put("publishedBy", operatorId);
        snapshot.put("publishedAt", fmt(now));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", taskId);
        row.put("version", planMapper.maxVersion(taskId) + 1);
        row.put("snapshot", JsonUtil.toJson(snapshot));
        row.put("publishedBy", operatorId);
        row.put("publishedAt", now);
        return row;
    }

    /** 组装快照内容：区域边界与版本、点位、作业要求 */
    private Map<String, Object> snapshot(Map<String, Object> task, Map<String, Object> extra) {
        Map<String, Object> area = mapper.selectArea(longOf(task.get("area_id"), "作业区"));
        if (area == null) {
            throw BizException.conflict("任务所属作业区已被删除");
        }
        Long taskId = longOf(task.get("id"), "任务");
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("taskId", taskId);
        snap.put("taskNo", task.get("task_no"));
        snap.put("goal", task.get("goal"));
        snap.put("areaId", area.get("id"));
        snap.put("areaName", area.get("name"));
        snap.put("areaBoundary", str(area.get("boundary")));
        snap.put("areaBoundaryVersion", area.get("boundary_version"));
        if (task.get("zone_id") != null) {
            Map<String, Object> zone = mapper.selectZone(longOf(task.get("zone_id"), "分区"));
            if (zone != null) {
                snap.put("zoneId", zone.get("id"));
                snap.put("zoneName", zone.get("name"));
                snap.put("zoneBoundary", str(zone.get("boundary")));
                snap.put("zoneBoundaryVersion", zone.get("boundary_version"));
            }
        } else {
            snap.put("zoneId", null);
            snap.put("zoneBoundary", null);
        }
        snap.put("execScope", task.get("exec_scope"));
        snap.put("execType", task.get("exec_type"));
        snap.put("priority", task.get("priority"));
        snap.put("startTime", task.get("start_time") == null ? null : fmt(task.get("start_time")));
        snap.put("endTime", task.get("end_time") == null ? null : fmt(task.get("end_time")));
        snap.put("materialRequirement", task.get("material_requirement"));
        List<Map<String, Object>> points = new ArrayList<>();
        for (Map<String, Object> p : mapper.listPoints(taskId)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", p.get("id"));
            item.put("name", p.get("name"));
            item.put("type", p.get("point_type"));
            item.put("longitude", p.get("longitude"));
            item.put("latitude", p.get("latitude"));
            item.put("mustArrive", num(p.get("must_arrive")) == 1);
            item.put("arriveRadius", p.get("arrive_radius"));
            item.put("minPhotos", p.get("min_photos"));
            item.put("minAudios", p.get("min_audios"));
            item.put("line", p.get("line_coords"));
            points.add(item);
        }
        snap.put("points", points);
        snap.put("extra", extra == null ? Map.of() : extra);
        return snap;
    }

    /** 兼容旧快照：快照正文不是 JSON 对象时按空快照处理 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> snapshotOf(Object json) {
        if (json == null || str(json).isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> m = JsonUtil.parseObject(str(json));
            return m == null ? new LinkedHashMap<>() : m;
        } catch (IllegalArgumentException ex) {
            return new LinkedHashMap<>();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extrasOf(Map<String, Object> snap) {
        Object extra = snap.get("extra");
        return extra instanceof Map<?, ?> m ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();
    }

    // ==================================================================
    // 权限与辅助
    // ==================================================================

    private Map<String, Object> load(Long id) {
        Map<String, Object> task = mapper.selectById(id);
        if (task == null) {
            throw BizException.notFound("任务不存在");
        }
        return task;
    }

    private Map<String, Object> loadPoint(Long id) {
        Map<String, Object> point = mapper.selectPoint(id);
        if (point == null) {
            throw BizException.notFound("点位不存在");
        }
        return point;
    }

    /** 系统管理员或任务所属单位的管理者 */
    private boolean isManager(LoginUser me, Map<String, Object> task) {
        if (me.isAdmin()) {
            return true;
        }
        return me.isOrgManager() && me.getOrgId() != null
                && me.getOrgId().equals(longOf(task.get("org_id"), "所属单位"));
    }

    /** 任务参与人：负责人或执行人（创建人若已不是管理者，仍可查看） */
    private boolean isMember(LoginUser me, Map<String, Object> task) {
        Long id = me.getId();
        return id.equals(longOf(task.get("leader_id"), "负责人"))
                || id.equals(longOf(task.get("executor_id"), "执行人"))
                || id.equals(longOf(task.get("created_by"), "创建人"));
    }

    /** 查看：本单位成员、参与人或管理员 */
    private void requireVisible(LoginUser me, Map<String, Object> task) {
        boolean sameOrg = me.getOrgId() != null
                && me.getOrgId().equals(longOf(task.get("org_id"), "所属单位"));
        if (!isManager(me, task) && !sameOrg && !isMember(me, task)) {
            throw BizException.forbidden("无权查看该任务：既不是本单位成员，也不是任务参与人");
        }
    }

    private void requireManager(LoginUser me, Map<String, Object> task) {
        if (!isManager(me, task)) {
            throw BizException.forbidden("仅系统管理员或本单位管理者可以执行此操作");
        }
    }

    private void requireMember(LoginUser me, Map<String, Object> task) {
        if (!isMember(me, task)) {
            throw BizException.forbidden("仅任务负责人或执行人可以执行此操作");
        }
    }

    /** 点位维护：管理者或任务负责人 */
    private void requirePointManager(LoginUser me, Map<String, Object> task) {
        boolean leader = me.getId().equals(longOf(task.get("leader_id"), "负责人"));
        if (!isManager(me, task) && !leader) {
            throw BizException.forbidden("仅管理者或任务负责人可以维护计划点位");
        }
    }

    /** 创建/修改时，单位管理者只能在本单位的作业区上建任务 */
    private void requireManagerOf(LoginUser me, Map<String, Object> area) {
        if (me.isAdmin()) {
            return;
        }
        if (!me.isOrgManager()) {
            throw BizException.forbidden("仅系统管理员或单位管理者可以创建任务");
        }
        if (me.getOrgId() == null || !me.getOrgId().equals(longOf(area.get("org_id"), "所属单位"))) {
            throw BizException.forbidden("单位管理者只能在本单位的作业区上创建任务");
        }
    }

    /** 已通过或已取消的任务不再接受点位变更 */
    private void requireOpen(Map<String, Object> task) {
        String status = str(task.get("status"));
        if (COMPLETED.equals(status) || CANCELLED.equals(status)) {
            throw BizException.conflict("任务已结束，不能再调整计划点位");
        }
    }

    /** 任务未结束时负责人、执行人（及系统通知）在关键节点收到站内通知 */
    private void notifyMembers(Long taskId, Map<String, Object> task, LoginUser sender, String content) {
        Long leader = longOf(task.get("leader_id"), "负责人");
        Long executor = longOf(task.get("executor_id"), "执行人");
        notificationService.send(leader, sender.getId(), "TASK", taskId, content);
        if (executor != null && !executor.equals(leader)) {
            notificationService.send(executor, sender.getId(), "TASK", taskId, content);
        }
    }

    /** 当前用户可做的操作：值为 null 表示可以执行，否则为不可执行的原因（页面据此禁用按钮并提示） */
    private Map<String, Object> actions(LoginUser me, Map<String, Object> task) {
        String status = str(task.get("status"));
        Map<String, Object> out = new LinkedHashMap<>();
        Long leader = longOf(task.get("leader_id"), "负责人");
        Long executor = longOf(task.get("executor_id"), "执行人");

        boolean manager = isManager(me, task);
        boolean member = isMember(me, task);
        boolean executorOrLeader = me.getId().equals(leader) || me.getId().equals(executor);

        out.put("edit", !manager ? "仅管理者可修改任务"
                : !EDITABLE.contains(status) ? "仅草稿或已退回的任务可以修改" : null);
        out.put("publish", !manager ? "仅管理者可下发任务"
                : !DRAFT.equals(status) ? "仅草稿状态可以下发"
                : executor == null ? "请先指定执行人" : null);
        boolean canStart = WAIT_START.equals(status) || WAIT_ACCEPT.equals(status);
        out.put("start", !executorOrLeader ? "仅负责人或执行人可以开始任务"
                : !canStart ? "仅已下发的任务可以开始" : null);
        out.put("submit", !executorOrLeader ? "仅负责人或执行人可以提交验收"
                : !(IN_PROGRESS.equals(status) || NEED_FIX.equals(status)) ? "仅进行中或已退回的任务可以提交验收"
                : num(task.get("arrived_points")) <= 0 ? "尚无到达核验成功的记录，不能提交验收" : null);
        out.put("cancel", !manager ? "仅管理者可以取消任务"
                : !CANCELLABLE.contains(status) ? "任务已结束，不能再取消" : null);
        out.put("delete", !manager ? "仅管理者可以删除任务"
                : !DELETABLE.contains(status) ? "仅草稿、已取消或已通过的任务可以删除" : null);
        out.put("setExecutor", !manager ? "仅管理者可以更换执行人"
                : !(EDITABLE.contains(status) || WAIT_START.equals(status) || WAIT_ACCEPT.equals(status))
                ? "任务进行中或已提交验收，不能更换执行人" : null);
        boolean pointManager = manager || me.getId().equals(leader);
        out.put("managePoints", !pointManager ? "仅管理者或任务负责人可以维护计划点位"
                : COMPLETED.equals(status) || CANCELLED.equals(status) ? "任务已结束，不能再调整计划点位" : null);
        out.put("checkin", !executorOrLeader ? "仅负责人或执行人可以打卡"
                : !IN_PROGRESS.equals(status) ? "任务开始后才能打卡" : null);
        out.put("accept", !manager ? "仅系统管理员或本单位管理者可以验收"
                : !WAIT_ACCEPTANCE.equals(status) ? "任务提交验收后才能验收" : null);
        out.put("export", null);
        out.put("roles", Map.of("manager", manager, "member", member, "executorOrLeader", executorOrLeader));
        return out;
    }

    private List<Map<String, Object>> members(Map<String, Object> task) {
        List<Map<String, Object>> out = new ArrayList<>();
        Long leader = longOf(task.get("leader_id"), "负责人");
        Long executor = longOf(task.get("executor_id"), "执行人");
        if (leader != null) {
            out.add(member(leader, task.get("leader_name"), "负责人"));
        }
        if (executor != null && !executor.equals(leader)) {
            out.add(member(executor, task.get("executor_name"), "执行人"));
        }
        return out;
    }

    private Map<String, Object> member(Long userId, Object name, String role) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("user_id", userId);
        m.put("real_name", name);
        m.put("role", role);
        return m;
    }

    private String roleOf(Map<String, Object> task, Long userId) {
        boolean leader = userId.equals(longOf(task.get("leader_id"), "负责人"));
        boolean executor = userId.equals(longOf(task.get("executor_id"), "执行人"));
        return leader && executor ? "负责人/执行人" : leader ? "负责人" : executor ? "执行人" : "打卡人";
    }

    private Map<String, Object> result(String result, String message, Map<String, Object> record) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("result", result);
        out.put("message", message);
        out.put("record", record);
        return out;
    }

    // ---------------- 类型转换 ----------------

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static long num(Object value) {
        return value instanceof Number n ? n.longValue() : longOf(value, "数值");
    }

    private static long longOf(Object value, String label) {
        if (value == null || str(value).isEmpty()) {
            return -1L;
        }
        if (value instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(str(value));
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(label + "格式错误");
        }
    }

    private static Double dbl(Object value) {
        if (value == null || str(value).isEmpty()) {
            return null;
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(str(value));
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("坐标必须是数字");
        }
    }

    private static int intOf(Object value, int fallback, String label) {
        Integer n = integer(value, label);
        return n == null ? fallback : n;
    }

    /** 整数参数：为空返回 null，非整数报 400 */
    private static Integer integer(Object value, String label) {
        Double d = dbl(value);
        if (d == null) {
            return null;
        }
        if (d != Math.floor(d) || d > Integer.MAX_VALUE) {
            throw BizException.badRequest(label + "必须是整数");
        }
        return d.intValue();
    }

    /** 可空的外键：为空返回 null */
    private static Long idOf(Object value) {
        return value == null || str(value).isEmpty() ? null : longOf(value, "编号");
    }

    /** 解析日期时间：yyyy-MM-dd 或 yyyy-MM-dd HH:mm[:ss] */
    private static Date date(Object raw, String label) {
        if (raw == null || str(raw).isEmpty()) {
            return null;
        }
        String text = str(raw).replace('/', '-').replace('T', ' ');
        LocalDateTime at;
        try {
            at = text.length() == 10 ? LocalDate.parse(text).atStartOfDay()
                    : LocalDateTime.parse(text.length() == 16 ? text + ":00" : text);
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest(label + "格式错误，应为 yyyy-MM-dd HH:mm:ss");
        }
        return Date.from(at.atZone(ZoneId.systemDefault()).toInstant());
    }

    private static String fmt(Object value) {
        if (value == null || str(value).isEmpty()) {
            return "";
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime().format(TIME);
        }
        if (value instanceof Date d) {
            return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime().format(TIME);
        }
        String text = str(value).replace('T', ' ');
        return text.length() >= 19 ? text.substring(0, 19) : text;
    }

    private static String fmtDistance(double meters) {
        return String.format(Locale.ROOT, "%.1f", meters);
    }
}
