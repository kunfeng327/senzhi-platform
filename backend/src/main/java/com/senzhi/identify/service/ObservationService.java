package com.senzhi.identify.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.Attachment;
import com.senzhi.common.file.FileService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.GeoUtil;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import com.senzhi.identify.entity.IdentifyResult;
import com.senzhi.identify.entity.IdentifyTask;
import com.senzhi.identify.entity.Observation;
import com.senzhi.identify.mapper.IdentifyResultMapper;
import com.senzhi.identify.mapper.IdentifyTaskMapper;
import com.senzhi.identify.mapper.ObservationAttachmentMapper;
import com.senzhi.identify.mapper.ObservationMapper;
import com.senzhi.identify.mapper.VerificationMapper;
import com.senzhi.species.entity.SpeciesSample;
import com.senzhi.species.mapper.SpeciesMapper;
import com.senzhi.species.service.SpeciesService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 观察记录：现场采集、样本关联、提交与申请复核、识别结果转观察记录。
 * 精确位置随记录受数据范围控制；公开列表只给出行政区 / 作业区名称。
 */
@Service
public class ObservationService {

    private static final Set<String> LOCATION_SOURCES = Set.of("GPS", "MAP", "MANUAL", "SIMULATED");
    private static final Set<String> PUBLIC_SCOPES = Set.of("FUZZY", "PRECISE", "PRIVATE");
    /** 新增、修改时可直接写入的状态；已通过复核须由专家复核产生 */
    private static final Set<String> EDITABLE_STATUSES = Set.of("DRAFT", "SUBMITTED");
    private static final int MAX_QUANTITY = 99999;

    private final ObservationMapper observationMapper;
    private final ObservationAttachmentMapper attachmentMapper;
    private final IdentifyTaskMapper taskMapper;
    private final IdentifyResultMapper resultMapper;
    private final VerificationMapper verificationMapper;
    private final SpeciesMapper speciesMapper;
    private final SpeciesService speciesService;
    private final FileService fileService;
    private final ModuleSupport support;

    public ObservationService(ObservationMapper observationMapper,
                              ObservationAttachmentMapper attachmentMapper,
                              IdentifyTaskMapper taskMapper, IdentifyResultMapper resultMapper,
                              VerificationMapper verificationMapper, SpeciesMapper speciesMapper,
                              SpeciesService speciesService, FileService fileService,
                              ModuleSupport support) {
        this.observationMapper = observationMapper;
        this.attachmentMapper = attachmentMapper;
        this.taskMapper = taskMapper;
        this.resultMapper = resultMapper;
        this.verificationMapper = verificationMapper;
        this.speciesMapper = speciesMapper;
        this.speciesService = speciesService;
        this.fileService = fileService;
        this.support = support;
    }

    // ------------------------------------------------------------------
    // 查询
    // ------------------------------------------------------------------

    /** 管理员看全部，单位管理者看本单位，其余只看本人 */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        Map<String, Object> p = Queries.scoped(request, Current.require(), "t.user_id", "t.org_id");
        return PageResult.of(p, () -> observationMapper.count(p), page -> observationMapper.page(p));
    }

    /** 公开列表：游客可看，仅已通过复核且非私有的记录，不返回经纬度 */
    public PageResult<Map<String, Object>> publicPage(HttpServletRequest request) {
        Map<String, Object> p = Queries.params(request);
        return PageResult.of(p, () -> observationMapper.publicCount(p),
                page -> observationMapper.publicPage(p));
    }

    /** 本人、本单位管理者或管理员可看：记录、样本、来源识别任务、复核历史与可做操作 */
    public Map<String, Object> detail(Long id) {
        LoginUser me = Current.require();
        Observation o = get(id);
        Current.requireOwner(o.getUserId(), o.getOrgId(), "无权查看他人的观察记录");

        Map<String, Object> out = observationMapper.selectRow(id);
        List<Map<String, Object>> samples = attachmentMapper.selectSamples(id);
        fileService.decorate(samples, "stored_name", "url");
        out.put("samples", samples);
        out.put("verifications", verificationMapper.listByTarget("OBSERVATION", id));
        out.put("identifyTask", identifyTaskOf(o.getIdentifyTaskId()));
        out.put("actions", actions(o, me));
        return out;
    }

    private Map<String, Object> identifyTaskOf(Long taskId) {
        if (taskId == null) {
            return null;
        }
        IdentifyTask task = taskMapper.selectById(taskId);
        if (task == null) {
            return null;
        }
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("id", task.getId());
        t.put("taskNo", task.getTaskNo());
        t.put("taskType", task.getTaskType());
        t.put("taskTypeName", IdentifyService.typeName(task.getTaskType()));
        t.put("status", task.getStatus());
        t.put("reviewStatus", task.getReviewStatus());
        Attachment attachment = fileService.find(task.getAttachmentId());
        t.put("attachmentUrl", attachment == null ? null : attachment.getUrl());
        return t;
    }

    /** 页面按钮是否可用的依据；原因由服务端给出，前端只做展示 */
    private Map<String, Object> actions(Observation o, LoginUser me) {
        boolean own = me.isAdmin() || me.getId().equals(o.getUserId());
        boolean editable = "DRAFT".equals(o.getStatus()) || "NEED_FIX".equals(o.getStatus());
        boolean requested = "REQUESTED".equals(o.getReviewStatus());
        String reason = deleteReason(o.getId());
        Map<String, Object> actions = new LinkedHashMap<>();
        actions.put("canEdit", own && editable);
        actions.put("canSubmit", own && editable);
        actions.put("canRequestReview", own && editable && !requested);
        actions.put("canDelete", reason == null);
        actions.put("deleteReason", reason);
        actions.put("canManageAttachments", own && !"APPROVED".equals(o.getStatus()));
        actions.put("canReview", (me.isExpert() || me.isAdmin()) && requested);
        return actions;
    }

    // ------------------------------------------------------------------
    // 新增与修改
    // ------------------------------------------------------------------

    @OpLog(value = "新增观察记录", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        Observation o = new Observation();
        apply(o, body);
        o.setObserveNo(Nos.next("OB"));
        o.setUserId(me.getId());
        o.setOrgId(me.getOrgId());
        o.setCoordSys("WGS84");
        o.setReviewStatus("NONE");
        o.setStatus(body.get("status") == null ? "DRAFT" : text(body.get("status")).toUpperCase());
        checkStatus(o);
        if ("SUBMITTED".equals(o.getStatus())) {
            checkSubmittable(o);
        }
        observationMapper.insert(o);
        linkSamples(o, ids(body.get("attachmentIds")), me);
        return o.getId();
    }

    /** 仅草稿、需补正的记录可修改；修改后若为已提交状态，须满足提交必填校验 */
    @OpLog(value = "修改观察记录", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Observation o = get(id);
        checkEditor(o, me);
        if (body.get("status") != null) {
            o.setStatus(text(body.get("status")).toUpperCase());
            checkStatus(o);
        }
        apply(o, body);
        if ("SUBMITTED".equals(o.getStatus())) {
            checkSubmittable(o);
        }
        // 补正后重新提交：回到待申请复核状态，上一轮专家意见仍保留在复核历史中
        if ("SUBMITTED".equals(o.getStatus())) {
            o.setReviewStatus("NONE");
        }
        observationMapper.update(o);
    }

    @OpLog(value = "提交观察记录", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public void submit(Long id) {
        LoginUser me = Current.require();
        Observation o = get(id);
        checkEditor(o, me);
        if (!"DRAFT".equals(o.getStatus()) && !"NEED_FIX".equals(o.getStatus())) {
            throw BizException.conflict("仅草稿或需补正的记录可以提交");
        }
        checkSubmittable(o);
        observationMapper.updateStatus(id, "SUBMITTED", "NONE", null);
    }

    /** 校验并填充请求中的可编辑字段；未传的字段保持原值 */
    private void apply(Observation o, Map<String, Object> body) {
        if (body.get("speciesId") != null) {
            Long speciesId = Queries.longOf(text(body.get("speciesId")), "物种");
            if (speciesId != null && speciesMapper.selectById(speciesId) == null) {
                throw BizException.notFound("物种不存在");
            }
            o.setSpeciesId(speciesId);
        }
        if (body.get("tentativeName") != null) {
            o.setTentativeName(Queries.optional(text(body.get("tentativeName")), 64, "暂定名"));
        }
        if (o.getObserveDate() == null || body.get("observeDate") != null) {
            String date = Queries.require(text(body.get("observeDate")), "观察日期");
            try {
                o.setObserveDate(LocalDate.parse(date.substring(0, 10)));
            } catch (DateTimeParseException | StringIndexOutOfBoundsException ex) {
                throw BizException.badRequest("观察日期格式应为 yyyy-MM-dd");
            }
        }
        if (body.get("habitat") != null) {
            o.setHabitat(Queries.optional(text(body.get("habitat")), 64, "生境"));
        }
        if (o.getQuantity() == null || body.get("quantity") != null) {
            int quantity = body.get("quantity") == null ? 1
                    : Queries.intOf(text(body.get("quantity")), 1);
            if (quantity < 1 || quantity > MAX_QUANTITY) {
                throw BizException.badRequest("数量须在 1 至 " + MAX_QUANTITY + " 之间");
            }
            o.setQuantity(quantity);
        }
        if (body.get("behavior") != null) {
            o.setBehavior(Queries.optional(text(body.get("behavior")), 255, "行为"));
        }
        if (body.get("description") != null) {
            o.setDescription(Queries.optional(text(body.get("description")), 1000, "说明"));
        }
        applyLocation(o, body);
        if (body.get("publicScope") != null || o.getPublicScope() == null) {
            String scope = body.get("publicScope") == null ? "FUZZY"
                    : text(body.get("publicScope")).toUpperCase();
            if (!PUBLIC_SCOPES.contains(scope)) {
                throw BizException.badRequest("公开范围只能是 FUZZY、PRECISE 或 PRIVATE");
            }
            o.setPublicScope(scope);
        }
        if (body.get("workAreaId") != null) {
            o.setWorkAreaId(Queries.longOf(text(body.get("workAreaId")), "作业区"));
        }
        if (body.get("taskId") != null) {
            o.setTaskId(Queries.longOf(text(body.get("taskId")), "调查任务"));
        }
        if (body.get("pointId") != null) {
            o.setPointId(Queries.longOf(text(body.get("pointId")), "计划点位"));
        }
    }

    /** 位置：坐标须合法；手工输入必须写原因，且不能带定位精度，不得视为 GPS 实测 */
    private void applyLocation(Observation o, Map<String, Object> body) {
        boolean hasLng = body.containsKey("longitude");
        boolean hasLat = body.containsKey("latitude");
        if (hasLng != hasLat) {
            throw BizException.badRequest("经度和纬度必须同时填写");
        }
        if (hasLng) {
            BigDecimal lng = decimal(body.get("longitude"), "经度");
            BigDecimal lat = decimal(body.get("latitude"), "纬度");
            if (lng == null || lat == null) {
                throw BizException.badRequest("请填写观察位置的经度和纬度");
            }
            GeoUtil.checkCoord(lng.doubleValue(), lat.doubleValue());
            o.setLongitude(lng);
            o.setLatitude(lat);
        }
        if (body.get("locationSource") != null || o.getLocationSource() == null) {
            String source = body.get("locationSource") == null ? ""
                    : text(body.get("locationSource")).toUpperCase();
            if (!LOCATION_SOURCES.contains(source)) {
                throw BizException.badRequest("位置来源只能是 GPS、MAP、MANUAL 或 SIMULATED");
            }
            o.setLocationSource(source);
        }
        if (body.containsKey("accuracyM")) {
            BigDecimal accuracy = decimal(body.get("accuracyM"), "定位精度");
            if (accuracy != null && accuracy.doubleValue() < 0) {
                throw BizException.badRequest("定位精度不能为负数");
            }
            o.setAccuracyM(accuracy);
        }
        if (body.containsKey("locatedAt")) {
            String locatedAt = text(body.get("locatedAt"));
            if (locatedAt == null || locatedAt.isEmpty()) {
                o.setLocatedAt(null);
            } else {
                try {
                    o.setLocatedAt(LocalDateTime.parse(locatedAt.replace(' ', 'T')));
                } catch (DateTimeParseException ex) {
                    throw BizException.badRequest("定位时间格式应为 yyyy-MM-dd HH:mm:ss");
                }
            }
        }
        if (body.get("manualReason") != null) {
            o.setManualReason(Queries.optional(text(body.get("manualReason")), 255, "人工补位原因"));
        }
        if ("MANUAL".equals(o.getLocationSource())) {
            if (o.getManualReason() == null) {
                throw BizException.badRequest("位置来源为手工输入时必须填写人工补位原因");
            }
            if (o.getAccuracyM() != null) {
                throw BizException.badRequest("手工输入的位置没有定位精度，不能填写精度，也不得视为 GPS 实测");
            }
        } else if (o.getManualReason() != null) {
            throw BizException.badRequest("人工补位原因仅适用于位置来源为手工输入的记录，人工补位不得标记为 GPS 实测");
        }
    }

    /** 提交（含直接以已提交状态保存）时的必填项：位置，以及物种或暂定名 */
    private void checkSubmittable(Observation o) {
        if (o.getLongitude() == null || o.getLatitude() == null) {
            throw BizException.badRequest("提交时须填写观察位置");
        }
        boolean identified = o.getSpeciesId() != null
                || (o.getTentativeName() != null && !o.getTentativeName().isBlank());
        if (!identified) {
            throw BizException.badRequest("提交时须选择物种或填写暂定名（不确定可填“待鉴定”）");
        }
    }

    private void checkStatus(Observation o) {
        if (!EDITABLE_STATUSES.contains(o.getStatus())) {
            throw BizException.badRequest("新增或修改时状态只能是 DRAFT（草稿）或 SUBMITTED（已提交）");
        }
    }

    // ------------------------------------------------------------------
    // 样本
    // ------------------------------------------------------------------

    /** 已上传的图片 / 音频保存为样本并关联到观察记录，一份媒体只计一条样本 */
    @OpLog(value = "观察记录关联样本", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public void addAttachments(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Observation o = get(id);
        checkOwner(o, me);
        checkSamplesChangeable(o);
        List<Long> ids = ids(body.get("attachmentIds"));
        if (ids.isEmpty()) {
            throw BizException.badRequest("请选择要关联的图片或音频");
        }
        linkSamples(o, ids, me);
    }

    /** 仅解除观察记录与样本的关联，样本仍保留在样本库 */
    @OpLog(value = "观察记录解除样本关联", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public void removeAttachment(Long id, Long sampleId) {
        LoginUser me = Current.require();
        Observation o = get(id);
        checkOwner(o, me);
        checkSamplesChangeable(o);
        if (attachmentMapper.deleteLink(id, sampleId) == 0) {
            throw BizException.notFound("该样本未关联到此观察记录");
        }
    }

    private void linkSamples(Observation o, List<Long> attachmentIds, LoginUser me) {
        for (Long attachmentId : attachmentIds) {
            Attachment attachment = fileService.get(attachmentId);
            support.checkAttachmentUsable(attachment, me);
            if (!"IMAGE".equals(attachment.getMediaType()) && !"AUDIO".equals(attachment.getMediaType())) {
                throw BizException.badRequest("样本只支持图片（JPG、JPEG、PNG）或音频（WAV、MP3）");
            }
            SpeciesSample sample = speciesService.createSample(attachmentId, o.getSpeciesId(),
                    attachment.getMediaType(), o.getId(), o.getWorkAreaId(), o.getOrgId(), me.getId(),
                    "OBSERVE", "观察记录 " + o.getObserveNo());
            if (sample.getObservationId() != null && !o.getId().equals(sample.getObservationId())) {
                throw BizException.conflict("文件「" + attachment.getOriginalName() + "」已是其他观察记录的样本");
            }
            // 同一样本重复关联时不重复写入
            if (attachmentMapper.countLink(o.getId(), sample.getId()) == 0) {
                attachmentMapper.insert(o.getId(), sample.getId());
            }
        }
    }

    /** 已通过专家复核的记录不能再变更样本，保证复核结论对应的内容不变 */
    private void checkSamplesChangeable(Observation o) {
        if ("APPROVED".equals(o.getStatus())) {
            throw BizException.conflict("已通过专家复核的记录不能变更样本");
        }
    }

    // ------------------------------------------------------------------
    // 申请复核、识别结果转观察记录、删除
    // ------------------------------------------------------------------

    /** 状态须为已提交或需补正；写复核状态与申请说明，并通知全部专家 */
    @OpLog(value = "观察记录申请专家复核", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public void requestReview(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        Observation o = get(id);
        checkOwner(o, me);
        if (!"SUBMITTED".equals(o.getStatus()) && !"NEED_FIX".equals(o.getStatus())) {
            throw BizException.conflict("仅已提交或需补正的记录可申请专家复核，请先提交");
        }
        if ("REQUESTED".equals(o.getReviewStatus())) {
            throw BizException.conflict("该记录已在专家复核队列中，请等待专家处理");
        }
        String background = Queries.optional(text(body.get("background")), 500, "观察背景");
        // observation 表没有申请说明列：申请说明写入 review_comment，上一轮专家意见保留在复核历史中
        observationMapper.updateReview(id, "REQUESTED", o.getStatus(),
                background == null ? null : "申请复核：" + background, null);
        support.notifyExperts(me.getId(), "OBSERVATION_REVIEW", id, me.getDisplayName() + " 提交的观察记录 "
                + o.getObserveNo() + " 申请专家复核" + (background == null ? "" : "：" + background));
    }

    /**
     * 识别结果转观察记录：species_id 取候选物种，identify_task_id 记录来源任务，
     * 任务附件作为样本（来源 IDENTIFY）关联；机器识别结果原样保留，不被覆盖。
     */
    @OpLog(value = "识别结果转观察记录", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public Long fromIdentify(Map<String, Object> body) {
        LoginUser me = Current.require();
        IdentifyTask task = taskMapper.selectById(requiredId(body.get("taskId"), "识别任务"));
        if (task == null) {
            throw BizException.notFound("识别任务不存在");
        }
        if (!me.isAdmin() && !me.getId().equals(task.getUserId())) {
            throw BizException.forbidden("只能保存本人提交的识别任务");
        }
        if (!"SUCCESS".equals(task.getStatus())) {
            throw BizException.conflict("仅识别成功的任务可保存为观察记录");
        }
        IdentifyResult result = resultMapper.selectById(requiredId(body.get("resultId"), "识别结果"));
        if (result == null || !task.getId().equals(result.getTaskId())) {
            throw BizException.badRequest("识别结果不属于该识别任务");
        }

        Observation o = new Observation();
        o.setObserveNo(Nos.next("OB"));
        o.setUserId(me.getId());
        o.setOrgId(me.getOrgId());
        o.setCoordSys("WGS84");
        o.setReviewStatus("NONE");
        o.setStatus("SUBMITTED");
        o.setIdentifyTaskId(task.getId());
        apply(o, body);
        // 物种与暂定名只取自机器识别结果，覆盖请求体中的同名字段
        o.setSpeciesId(result.getSpeciesId());
        o.setTentativeName(result.getSpeciesId() == null
                ? (result.getLabel() == null ? "待鉴定" : result.getLabel()) : null);
        checkSubmittable(o);
        observationMapper.insert(o);

        Attachment attachment = fileService.get(task.getAttachmentId());
        SpeciesSample sample = speciesService.createSample(task.getAttachmentId(), o.getSpeciesId(),
                attachment.getMediaType(), o.getId(), null, me.getOrgId(), me.getId(), "IDENTIFY",
                "来自识别任务 " + task.getTaskNo());
        if (attachmentMapper.countLink(o.getId(), sample.getId()) == 0) {
            attachmentMapper.insert(o.getId(), sample.getId());
        }
        return o.getId();
    }

    /** 不可删除的原因；返回 null 表示可删 */
    public String deleteReason(Long id) {
        Observation o = observationMapper.selectById(id);
        return o == null ? "观察记录不存在" : deleteReason(o);
    }

    private String deleteReason(Observation o) {
        LoginUser me = Current.require();
        if (me.isAdmin()) {
            return null;
        }
        if (!me.getId().equals(o.getUserId())) {
            return "只能删除本人的观察记录";
        }
        if ("APPROVED".equals(o.getStatus())) {
            return "已通过专家复核的记录不能删除";
        }
        if ("REQUESTED".equals(o.getReviewStatus())) {
            return "记录正在等待专家复核，不能删除";
        }
        // 关联任务的记录是任务成果的一部分，须保留；仅草稿或未关联任务的记录可删
        if (!"DRAFT".equals(o.getStatus()) && (o.getTaskId() != null || o.getIdentifyTaskId() != null)) {
            return "关联调查任务或识别任务的记录不能删除";
        }
        return null;
    }

    @OpLog(value = "删除观察记录", bizType = "OBSERVATION")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        String reason = deleteReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        attachmentMapper.deleteByObservation(id);
        observationMapper.deleteSamplesOf(id);
        observationMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除观察记录", bizType = "OBSERVATION")
    public BatchResult batchDelete(List<Long> ids) {
        return BatchResult.run(ids, id -> {
            try {
                delete(id);
                return null;
            } catch (BizException ex) {
                return ex.getMessage();
            }
        });
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private Observation get(Long id) {
        Observation o = observationMapper.selectById(id);
        if (o == null) {
            throw BizException.notFound("观察记录不存在");
        }
        return o;
    }

    private void checkOwner(Observation o, LoginUser me) {
        if (!me.isAdmin() && !me.getId().equals(o.getUserId())) {
            throw BizException.forbidden("只能操作本人的观察记录");
        }
    }

    /** 可编辑状态：草稿、需补正 */
    private void checkEditor(Observation o, LoginUser me) {
        checkOwner(o, me);
        if (!"DRAFT".equals(o.getStatus()) && !"NEED_FIX".equals(o.getStatus())) {
            throw BizException.conflict("仅草稿或需补正的记录可以修改");
        }
    }

    private static BigDecimal decimal(Object value, String field) {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(field + "必须是数字");
        }
    }

    /** 附件 id 列表：去重、去空，逐项校验格式 */
    private static List<Long> ids(Object raw) {
        Set<Long> ids = new LinkedHashSet<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    ids.add(Queries.longOf(String.valueOf(item).trim(), "附件"));
                }
            }
        }
        return new ArrayList<>(ids);
    }

    private static Long requiredId(Object value, String field) {
        Long id = Queries.longOf(text(value), field);
        if (id == null) {
            throw BizException.badRequest(field + "不能为空");
        }
        return id;
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }
}
