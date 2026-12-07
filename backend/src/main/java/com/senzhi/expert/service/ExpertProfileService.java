package com.senzhi.expert.service;

import com.senzhi.auth.entity.Role;
import com.senzhi.auth.mapper.RoleMapper;
import com.senzhi.auth.mapper.UserMapper;
import com.senzhi.common.aop.OpLog;
import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.FileService;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import com.senzhi.expert.entity.ExpertProfile;
import com.senzhi.expert.mapper.ExpertProfileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 专家申请与认证。专家身份只能通过管理员审核申请（或管理员在账号管理中授权）获得，
 * 审核通过时在服务端授予 EXPERT 角色，并写入审核记录与操作日志。
 */
@Service
public class ExpertProfileService {

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";

    private final ExpertProfileMapper profileMapper;
    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final FileService fileService;
    private final NotificationService notificationService;

    public ExpertProfileService(ExpertProfileMapper profileMapper, RoleMapper roleMapper,
                                UserMapper userMapper, FileService fileService,
                                NotificationService notificationService) {
        this.profileMapper = profileMapper;
        this.roleMapper = roleMapper;
        this.userMapper = userMapper;
        this.fileService = fileService;
        this.notificationService = notificationService;
    }

    /** 我的专家资料；从未申请过时返回 null */
    public Map<String, Object> myProfile() {
        LoginUser me = Current.require();
        return toView(profileMapper.selectByUserId(me.getId()), me);
    }

    /** 已认证专家的专业方向，用于下拉 */
    public List<Map<String, Object>> directions() {
        return profileMapper.directions();
    }

    /** 提交申请：已有待审核或已认证的资料时不能重复申请 */
    @OpLog(value = "提交专家申请", bizType = "EXPERT_PROFILE")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> apply(Map<String, Object> body) {
        LoginUser me = Current.require();
        String direction = Queries.require(Objects.toString(body.get("direction"), ""), "专业方向");
        if (direction.length() > 64) {
            throw BizException.badRequest("专业方向不能超过64个字符");
        }
        String bio = Queries.optional(Objects.toString(body.get("bio"), ""), 500, "个人简介");
        Long attachmentId = Queries.longOf(Objects.toString(body.get("attachmentId"), ""), "证明材料");
        if (attachmentId == null) {
            throw BizException.badRequest("请上传证明材料");
        }
        // 证明材料必须是已上传的真实附件
        fileService.get(attachmentId);

        ExpertProfile existing = profileMapper.selectByUserId(me.getId());
        if (existing != null && !STATUS_REJECTED.equals(existing.getStatus())) {
            throw BizException.conflict(STATUS_PENDING.equals(existing.getStatus())
                    ? "你已提交过专家申请，请等待审核" : "你已是认证专家，无需重复申请");
        }

        if (existing != null) {
            existing.setDirection(direction);
            existing.setBio(bio);
            existing.setProofAttachmentId(attachmentId);
            profileMapper.reapply(existing);
        } else {
            existing = new ExpertProfile();
            existing.setUserId(me.getId());
            existing.setDirection(direction);
            existing.setBio(bio);
            existing.setProofAttachmentId(attachmentId);
            existing.setStatus(STATUS_PENDING);
            profileMapper.insert(existing);
        }
        fileService.relate("EXPERT_PROFILE", existing.getId(), List.of(attachmentId));
        return toView(profileMapper.selectByUserId(me.getId()), me);
    }

    /** 管理员分页查询申请，可按状态筛选 */
    public PageResult<Map<String, Object>> pageApplications(HttpServletRequest request) {
        Current.requireAdmin("仅管理员可查看专家申请");
        Map<String, Object> p = Queries.params(request);
        PageResult<Map<String, Object>> result =
                PageResult.of(p, () -> profileMapper.count(p), page -> profileMapper.page(p));
        fileService.decorate(result.getList(), "proof_stored", "proof_url");
        return result;
    }

    /** 审核申请：通过时授予 EXPERT 角色并通知申请人 */
    @OpLog(value = "审核专家申请", bizType = "EXPERT_PROFILE")
    @Transactional(rollbackFor = Exception.class)
    public void review(Long id, Map<String, Object> body) {
        LoginUser me = Current.requireAdmin("仅管理员可审核专家申请");
        String conclusion = Objects.toString(body.get("conclusion"), "");
        String opinion = Queries.optional(Objects.toString(body.get("opinion"), ""), 500, "审核意见");
        boolean approve = "APPROVE".equals(conclusion);
        if (!approve && !"REJECT".equals(conclusion)) {
            throw BizException.badRequest("审核结论只能是 APPROVE 或 REJECT");
        }
        if (!approve && (opinion == null)) {
            throw BizException.badRequest("退回申请时请填写审核意见");
        }
        ExpertProfile profile = profileMapper.selectById(id);
        if (profile == null) {
            throw BizException.notFound("申请不存在");
        }
        String status = approve ? STATUS_APPROVED : STATUS_REJECTED;
        if (profileMapper.updateReview(id, status, opinion, me.getId()) == 0) {
            throw BizException.conflict("该申请已被处理，请刷新后查看");
        }
        profileMapper.insertReview(id, me.getId(), conclusion, opinion);

        if (approve) {
            Role role = roleMapper.selectByCode(LoginUser.EXPERT);
            if (role == null) {
                throw BizException.conflict("系统未配置专家角色，无法授予");
            }
            // 已有 EXPERT 角色的不重复授权
            if (!userMapper.selectRoleCodes(profile.getUserId()).contains(LoginUser.EXPERT)) {
                roleMapper.grant(profile.getUserId(), role.getId(), me.getId());
            }
        }
        notificationService.send(profile.getUserId(), me.getId(), "EXPERT_REVIEW", id,
                approve ? "你的专家申请已审核通过，已获得专家权限，可进入专家工作台处理分派的问题。"
                        : "你的专家申请被退回：" + opinion + "。可修改材料后重新提交。");
    }

    /** 仅待审核的申请可删除（本人或管理员） */
    @OpLog(value = "删除专家申请", bizType = "EXPERT_PROFILE")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        LoginUser me = Current.require();
        ExpertProfile profile = profileMapper.selectById(id);
        if (profile == null || (!me.isAdmin() && !me.getId().equals(profile.getUserId()))) {
            throw BizException.notFound("申请不存在或无权删除");
        }
        if (!STATUS_PENDING.equals(profile.getStatus())) {
            throw BizException.conflict("仅待审核的申请可以删除");
        }
        // 尚未审核的申请直接删除；已审核的记录作为认证依据保留
        profileMapper.deletePending(id);
    }

    @OpLog(value = "批量删除专家申请", bizType = "EXPERT_PROFILE")
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchDelete(List<Long> ids) {
        Current.require();
        return BatchResult.run(ids, id -> {
            delete(id);
            return null;
        });
    }

    private Map<String, Object> toView(ExpertProfile profile, LoginUser me) {
        if (profile == null) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", profile.getId());
        out.put("userId", profile.getUserId());
        out.put("username", me.getUsername());
        out.put("realName", me.getRealName());
        out.put("direction", profile.getDirection());
        out.put("bio", profile.getBio());
        out.put("status", profile.getStatus());
        out.put("reviewOpinion", profile.getReviewOpinion());
        out.put("reviewedAt", profile.getReviewedAt());
        out.put("createdAt", profile.getCreatedAt());
        if (profile.getProofAttachmentId() != null) {
            var att = fileService.find(profile.getProofAttachmentId());
            out.put("proofUrl", att == null ? null : att.getUrl());
            out.put("proofName", att == null ? null : att.getOriginalName());
        } else {
            out.put("proofUrl", null);
            out.put("proofName", null);
        }
        out.put("hasExpertRole", me.isExpert());
        return out;
    }
}
