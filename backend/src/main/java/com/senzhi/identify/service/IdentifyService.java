package com.senzhi.identify.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.auth.Scope;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.Attachment;
import com.senzhi.common.file.FileService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.JsonUtil;
import com.senzhi.common.util.Nos;
import com.senzhi.common.util.Queries;
import com.senzhi.identify.entity.IdentifyResult;
import com.senzhi.identify.entity.IdentifyTask;
import com.senzhi.identify.mapper.IdentifyResultMapper;
import com.senzhi.identify.mapper.IdentifyTaskMapper;
import com.senzhi.identify.mapper.VerificationMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 识图（动物 / 植物 / 个体比对 / 无人机计数）与知音（声音辨识）任务。
 * 识别调用统一经 SimulateClient，模式为 SIMULATED，结果来源标明“模拟结果”。
 */
@Service
public class IdentifyService {

    private static final Map<String, String> TYPE_NAMES = Map.of(
            "ANIMAL", "动物识别", "PLANT", "植物识别", "INDIVIDUAL", "动物个体比对",
            "COUNT", "无人机目标计数", "AUDIO", "声音辨识");

    private final IdentifyTaskMapper taskMapper;
    private final IdentifyResultMapper resultMapper;
    private final VerificationMapper verificationMapper;
    private final FileService fileService;
    private final SimulateClient simulateClient;
    private final ModuleSupport support;

    public IdentifyService(IdentifyTaskMapper taskMapper, IdentifyResultMapper resultMapper,
                           VerificationMapper verificationMapper, FileService fileService,
                           SimulateClient simulateClient, ModuleSupport support) {
        this.taskMapper = taskMapper;
        this.resultMapper = resultMapper;
        this.verificationMapper = verificationMapper;
        this.fileService = fileService;
        this.simulateClient = simulateClient;
        this.support = support;
    }

    public static String typeName(String type) {
        return TYPE_NAMES.getOrDefault(type, type);
    }

    /** 本人任务；管理员可看全部。识别任务没有单位归属，单位管理者同样只看本人 */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        LoginUser me = Current.require();
        Map<String, Object> p = Queries.scoped(request, me, "t.user_id", "t.user_id");
        p.put("scope", me.isAdmin() ? Scope.all()
                : new Scope(Scope.SELF, me.getId(), null, "t.user_id", "t.user_id"));
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> taskMapper.count(p), page -> taskMapper.page(p));
        fileService.decorate(result.getList(), "stored_name", "url");
        return result;
    }

    /**
     * 创建任务并同步识别：PENDING → RUNNING → SUCCESS / FAILED。
     * 模拟接口超时属于可预期的业务结果，任务以 FAILED 落库而不是回滚，便于用户查看原因并重新提交。
     */
    @OpLog(value = "提交识别任务", bizType = "IDENTIFY")
    @Transactional(rollbackFor = Exception.class)
    public Long create(Map<String, Object> body) {
        LoginUser me = Current.require();
        String taskType = text(body.get("taskType")).toUpperCase(Locale.ROOT);
        if (!SimulateClient.TASK_TYPES.contains(taskType)) {
            throw BizException.badRequest("识别类型无效");
        }
        Long attachmentId = Queries.longOf(text(body.get("attachmentId")), "文件");
        if (attachmentId == null) {
            throw BizException.badRequest("请先上传待识别的文件");
        }
        Attachment attachment = fileService.get(attachmentId);
        checkAttachmentType(taskType, attachment);
        support.checkAttachmentUsable(attachment, me);
        boolean fail = body.get("simulateFail") != null
                && Boolean.parseBoolean(String.valueOf(body.get("simulateFail")));
        return run(me, taskType, attachmentId, fail);
    }

    @OpLog(value = "重新提交识别任务", bizType = "IDENTIFY")
    @Transactional(rollbackFor = Exception.class)
    public Long resubmit(Long id) {
        LoginUser me = Current.require();
        IdentifyTask task = getTask(id);
        checkOwner(task, me);
        if (!"FAILED".equals(task.getStatus())) {
            throw BizException.conflict("仅识别失败的任务可重新提交");
        }
        return run(me, task.getTaskType(), task.getAttachmentId(), false);
    }

    /** 附件类型与任务类型须一致，格式与大小限制由公共上传接口统一保证 */
    private void checkAttachmentType(String taskType, Attachment attachment) {
        String need = "AUDIO".equals(taskType) ? "AUDIO" : "IMAGE";
        if (!need.equals(attachment.getMediaType())) {
            throw BizException.badRequest("AUDIO".equals(taskType)
                    ? "声音辨识只支持 WAV、MP3 音频（不超过 30MB），请上传音频文件"
                    : typeName(taskType) + "只支持 JPG、JPEG、PNG 图片（不超过 10MB），请上传图片文件");
        }
    }

    /** 新建任务并同步调用识别接口，写入调用模式、结果来源与起止时间 */
    private Long run(LoginUser me, String taskType, Long attachmentId, boolean simulateFail) {
        Date now = new Date();
        IdentifyTask task = new IdentifyTask();
        task.setTaskNo(Nos.next("ID"));
        task.setUserId(me.getId());
        task.setTaskType(taskType);
        task.setAttachmentId(attachmentId);
        task.setMode(SimulateClient.MODE);
        task.setStatus("PENDING");
        task.setRequestTime(now);
        task.setReviewStatus("NONE");
        taskMapper.insert(task);

        taskMapper.updateStatus(task.getId(), "RUNNING", null, null);
        SimulateClient.Request request = new SimulateClient.Request();
        request.setTaskType(taskType);
        request.setAttachmentId(attachmentId);
        request.setSimulateFail(simulateFail);
        try {
            SimulateClient.Response response = simulateClient.identify(request);
            int rank = 1;
            for (SimulateClient.Candidate c : response.getCandidates()) {
                IdentifyResult r = new IdentifyResult();
                r.setTaskId(task.getId());
                r.setRankNo(rank++);
                r.setSpeciesId(c.getSpeciesId());
                r.setIndividualNo(c.getIndividualNo());
                r.setTargetCount(c.getTargetCount());
                r.setBoxes(c.getBoxes());
                r.setScore(c.getScore());
                r.setLabel(c.getLabel());
                r.setResultSource(c.getResultSource());
                resultMapper.insert(r);
            }
            taskMapper.updateStatus(task.getId(), "SUCCESS", null, new Date());
        } catch (SimulateClient.SimulateException ex) {
            taskMapper.updateStatus(task.getId(), "FAILED", ex.getMessage(), new Date());
        }
        return task.getId();
    }

    /** 任务详情：附件、候选结果（带示例置信度）、复核记录与当前用户可做的操作 */
    public Map<String, Object> detail(Long id) {
        LoginUser me = Current.require();
        IdentifyTask task = getTask(id);
        checkOwner(task, me);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", task.getId());
        out.put("taskNo", task.getTaskNo());
        out.put("taskType", task.getTaskType());
        out.put("taskTypeName", typeName(task.getTaskType()));
        out.put("mode", task.getMode());
        out.put("status", task.getStatus());
        out.put("requestTime", task.getRequestTime());
        out.put("finishTime", task.getFinishTime());
        out.put("errorMsg", task.getErrorMsg());
        out.put("reviewStatus", task.getReviewStatus());
        out.put("reviewRequest", task.getReviewRequest());
        out.put("simulated", SimulateClient.MODE.equals(task.getMode()));

        Attachment attachment = fileService.get(task.getAttachmentId());
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("id", attachment.getId());
        file.put("url", attachment.getUrl());
        file.put("originalName", attachment.getOriginalName());
        file.put("mediaType", attachment.getMediaType());
        out.put("attachment", file);

        List<Map<String, Object>> results = resultMapper.selectByTask(id);
        results.forEach(r -> r.put("boxes", boxesOf(r.get("boxes"))));
        out.put("results", results);
        out.put("verifications", verificationMapper.listByTarget("IDENTIFY", id));

        String success = "SUCCESS".equals(task.getStatus()) ? null : "仅识别成功的任务可操作";
        Map<String, Object> actions = new LinkedHashMap<>();
        boolean requested = "REQUESTED".equals(task.getReviewStatus());
        // 能打开详情即为本人的任务（或管理员），下面只判断状态
        actions.put("canResubmit", "FAILED".equals(task.getStatus()));
        actions.put("resubmitReason", "FAILED".equals(task.getStatus()) ? null : "仅识别失败的任务可重新提交");
        actions.put("canRequestReview", success == null && !requested);
        actions.put("requestReviewReason", success != null ? success : requested ? "任务已在专家复核队列中" : null);
        actions.put("canSaveObservation", success == null && !results.isEmpty());
        actions.put("saveObservationReason", success != null ? success
                : results.isEmpty() ? "任务没有可保存的识别结果" : null);
        actions.put("canReview", (me.isExpert() || me.isAdmin()) && requested);
        out.put("actions", actions);
        return out;
    }

    /** 矩形框列存的是 JSON 字符串，转成数组便于页面绘制 */
    private static List<Object> boxesOf(Object boxes) {
        return boxes == null ? List.of() : JsonUtil.parseArray(String.valueOf(boxes));
    }

    /** 申请专家复核：仅识别成功的任务，并通知全部专家 */
    @OpLog(value = "识别任务申请专家复核", bizType = "IDENTIFY")
    @Transactional(rollbackFor = Exception.class)
    public void requestReview(Long id, Map<String, Object> body) {
        LoginUser me = Current.require();
        IdentifyTask task = getTask(id);
        checkOwner(task, me);
        if (!"SUCCESS".equals(task.getStatus())) {
            throw BizException.conflict("仅识别成功的任务可申请专家复核");
        }
        if ("REQUESTED".equals(task.getReviewStatus())) {
            throw BizException.conflict("该任务已在专家复核队列中，请等待专家处理");
        }
        String background = Queries.optional(text(body.get("background")), 500, "观察背景");
        taskMapper.updateReview(id, "REQUESTED", background);
        support.notifyExperts(me.getId(), "IDENTIFY_REVIEW", id, me.getDisplayName() + " 提交的识别任务 "
                + task.getTaskNo() + "（" + typeName(task.getTaskType()) + "）申请专家确认"
                + (background == null ? "" : "：" + background));
    }

    public String deleteReason(Long id) {
        IdentifyTask task = taskMapper.selectById(id);
        if (task == null) {
            return "识别任务不存在";
        }
        return isOwner(task, Current.require()) ? null : "只能删除本人提交的识别任务";
    }

    @OpLog(value = "删除识别任务", bizType = "IDENTIFY")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        String reason = deleteReason(id);
        if (reason != null) {
            throw BizException.conflict(reason);
        }
        taskMapper.logicDelete(id);
    }

    @OpLog(value = "批量删除识别任务", bizType = "IDENTIFY")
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

    /** 本人或管理员 */
    private boolean isOwner(IdentifyTask task, LoginUser me) {
        return me.isAdmin() || me.getId().equals(task.getUserId());
    }

    private IdentifyTask getTask(Long id) {
        IdentifyTask task = taskMapper.selectById(id);
        if (task == null) {
            throw BizException.notFound("识别任务不存在");
        }
        return task;
    }

    private void checkOwner(IdentifyTask task, LoginUser me) {
        if (!isOwner(task, me)) {
            throw BizException.forbidden("只能查看本人提交的识别任务");
        }
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }
}
