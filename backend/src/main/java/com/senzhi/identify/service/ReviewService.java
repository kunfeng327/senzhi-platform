package com.senzhi.identify.service;

import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.FileService;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.Queries;
import com.senzhi.identify.entity.IdentifyTask;
import com.senzhi.identify.entity.Observation;
import com.senzhi.identify.entity.Verification;
import com.senzhi.identify.mapper.IdentifyTaskMapper;
import com.senzhi.identify.mapper.ObservationMapper;
import com.senzhi.identify.mapper.VerificationMapper;
import com.senzhi.species.mapper.SpeciesMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.Date;
import java.util.Map;
import java.util.Set;

/**
 * 专家复核：待复核队列与复核结论。
 * 每次复核新增一条 verification，机器识别结果与申请人的原始记录不被覆盖；
 * 业务状态随结论同步，并通知提交人。
 */
@Service("identifyReviewService")
public class ReviewService {

    private static final Set<String> TARGET_TYPES = Set.of("OBSERVATION", "IDENTIFY");
    private static final Set<String> CONCLUSIONS = Set.of("CONFIRMED", "NEED_MATERIAL", "UNCERTAIN");
    /** observation.review_comment 列长 500 */
    private static final int COMMENT_MAX = 500;

    private final VerificationMapper verificationMapper;
    private final ObservationMapper observationMapper;
    private final IdentifyTaskMapper taskMapper;
    private final SpeciesMapper speciesMapper;
    private final FileService fileService;
    private final NotificationService notificationService;

    public ReviewService(VerificationMapper verificationMapper, ObservationMapper observationMapper,
                         IdentifyTaskMapper taskMapper, SpeciesMapper speciesMapper,
                         FileService fileService, NotificationService notificationService) {
        this.verificationMapper = verificationMapper;
        this.observationMapper = observationMapper;
        this.taskMapper = taskMapper;
        this.speciesMapper = speciesMapper;
        this.fileService = fileService;
        this.notificationService = notificationService;
    }

    /** 复核后的通知对象与内容 */
    private record Notified(Long receiverId, String content) {
    }

    /** 待复核队列：观察记录与识别任务的并集，含样本缩略图 */
    public PageResult<Map<String, Object>> page(HttpServletRequest request) {
        requireReviewer();
        Map<String, Object> p = Queries.params(request);
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> verificationMapper.countQueue(p), page -> verificationMapper.queue(p));
        fileService.decorate(result.getList(), "thumb_stored", "thumb_url");
        return result;
    }

    /**
     * 复核结论：CONFIRMED 确认 / NEED_MATERIAL 需补充材料 / UNCERTAIN 暂不能确定。
     * 目标不存在或不在待复核状态时返回 409，避免重复复核。
     */
    @OpLog(value = "专家复核", bizType = "VERIFICATION")
    @Transactional(rollbackFor = Exception.class)
    public void review(Map<String, Object> body) {
        LoginUser me = requireReviewer();
        String targetType = text(body.get("targetType")).toUpperCase();
        if (!TARGET_TYPES.contains(targetType)) {
            throw BizException.badRequest("复核对象类型无效");
        }
        String conclusion = text(body.get("conclusion")).toUpperCase();
        if (!CONCLUSIONS.contains(conclusion)) {
            throw BizException.badRequest("复核结论无效");
        }
        String opinion = Queries.optional(text(body.get("opinion")), 1000, "复核意见");
        if (!"CONFIRMED".equals(conclusion) && opinion == null) {
            throw BizException.badRequest("请填写复核意见，说明需要补充的材料或不能确定的原因");
        }
        Long speciesId = Queries.longOf(text(body.get("speciesId")), "结论物种");
        if (speciesId != null && speciesMapper.selectById(speciesId) == null) {
            throw BizException.notFound("结论物种不存在");
        }
        Long targetId = Queries.longOf(text(body.get("targetId")), "复核对象");
        if (targetId == null) {
            throw BizException.badRequest("请选择要复核的记录");
        }

        Verification v = new Verification();
        v.setTargetType(targetType);
        v.setTargetId(targetId);
        v.setExpertId(me.getId());
        v.setConclusion(conclusion);
        v.setSpeciesId(speciesId);
        v.setOpinion(opinion);
        v.setCreatedAt(new Date());
        Notified notified = "OBSERVATION".equals(targetType) ? reviewObservation(v) : reviewIdentify(v);
        verificationMapper.insert(v);
        // 专家复核自己的记录时不给自己发通知
        if (!me.getId().equals(notified.receiverId())) {
            notificationService.send(notified.receiverId(), me.getId(), "REVIEW", targetId,
                    notified.content());
        }
    }

    /**
     * 观察记录：确认 → 已通过；需补充材料 → 需补正并写入意见；暂不能确定 → 保持已提交并写入意见。
     * 专家给出的结论物种作为记录的最终物种，机器建议仍保留在识别结果中。
     */
    private Notified reviewObservation(Verification v) {
        Observation o = observationMapper.selectById(v.getTargetId());
        if (o == null || !"REQUESTED".equals(o.getReviewStatus())) {
            throw BizException.conflict("该观察记录不存在或已不在待复核状态");
        }
        String status = switch (v.getConclusion()) {
            case "CONFIRMED" -> "APPROVED";
            case "NEED_MATERIAL" -> "NEED_FIX";
            default -> "SUBMITTED";
        };
        // 仅当仍处于待复核状态时生效：两位专家同时处理时只有先提交的生效
        int updated = observationMapper.updateReviewIfRequested(v.getTargetId(), v.getConclusion(), status,
                cut(v.getOpinion()), v.getSpeciesId());
        if (updated == 0) {
            throw BizException.conflict("该观察记录已被其他专家复核");
        }
        return new Notified(o.getUserId(), "您提交的观察记录 " + o.getObserveNo() + conclusionText(v)
                + appendOpinion(v.getOpinion()));
    }

    /** 识别任务：只更新复核状态，任务状态与机器识别结果均不改变 */
    private Notified reviewIdentify(Verification v) {
        IdentifyTask task = taskMapper.selectById(v.getTargetId());
        if (task == null || !"REQUESTED".equals(task.getReviewStatus())) {
            throw BizException.conflict("该识别任务不存在或已不在待复核状态");
        }
        if (taskMapper.updateReviewIfRequested(v.getTargetId(), v.getConclusion()) == 0) {
            throw BizException.conflict("该识别任务已被其他专家复核");
        }
        return new Notified(task.getUserId(), "您提交的识别任务 " + task.getTaskNo() + "（"
                + IdentifyService.typeName(task.getTaskType()) + "）" + conclusionText(v)
                + appendOpinion(v.getOpinion()));
    }

    /** 如“已有专家复核结论：确认” */
    private static String conclusionText(Verification v) {
        String name = switch (v.getConclusion()) {
            case "CONFIRMED" -> "确认";
            case "NEED_MATERIAL" -> "需补充材料";
            default -> "暂不能确定";
        };
        return "已有专家复核结论：" + name;
    }

    private static String appendOpinion(String opinion) {
        return opinion == null ? "" : "。意见：" + opinion;
    }

    private static String cut(String text) {
        return text == null ? null : text.length() > COMMENT_MAX ? text.substring(0, COMMENT_MAX) : text;
    }

    private static LoginUser requireReviewer() {
        LoginUser me = Current.require();
        if (!me.isExpert() && !me.isAdmin()) {
            throw BizException.forbidden("仅专家或管理员可处理复核");
        }
        return me;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
