package com.senzhi.expert.controller;

import com.senzhi.common.auth.GuestAllowed;
import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.expert.service.ExpertProfileService;
import com.senzhi.expert.service.ExpertQuestionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 专家申请与认证、专家问答（/api/expert）。
 * 权限与数据归属在 Service 中校验；公开问答列表允许游客访问。
 */
@RestController
@RequestMapping("/api/expert")
public class ExpertController {

    private final ExpertProfileService profileService;
    private final ExpertQuestionService questionService;

    public ExpertController(ExpertProfileService profileService, ExpertQuestionService questionService) {
        this.profileService = profileService;
        this.questionService = questionService;
    }

    // ---------------- 专家申请与认证 ----------------

    @PostMapping("/apply")
    public ApiResponse<Map<String, Object>> apply(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("申请已提交，请等待管理员审核", profileService.apply(body));
    }

    @GetMapping("/profile")
    public ApiResponse<Map<String, Object>> profile() {
        return ApiResponse.success(profileService.myProfile());
    }

    @GetMapping("/applications")
    public ApiResponse<PageResult<Map<String, Object>>> applications(HttpServletRequest request) {
        return ApiResponse.success(profileService.pageApplications(request));
    }

    @PostMapping("/applications/{id}/review")
    public ApiResponse<Void> review(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        profileService.review(id, body);
        return ApiResponse.message("审核完成");
    }

    @PostMapping("/applications/{id}/delete")
    public ApiResponse<Void> deleteApplication(@PathVariable Long id) {
        profileService.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/applications/batch-delete")
    public ApiResponse<BatchResult> batchDeleteApplications(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("批量删除完成", profileService.batchDelete(ids(body.get("ids"))));
    }

    @GetMapping("/directions")
    public ApiResponse<List<Map<String, Object>>> directions() {
        return ApiResponse.success(profileService.directions());
    }

    // ---------------- 专家问答 ----------------

    /** public=1 为游客可访问的公开问答；其余须登录 */
    @GuestAllowed
    @GetMapping("/questions")
    public ApiResponse<PageResult<Map<String, Object>>> questions(HttpServletRequest request) {
        return ApiResponse.success(questionService.page(request));
    }

    /** 已公开且已答复的问题游客可见，其余仅提问人、受理专家与管理员 */
    @GuestAllowed
    @GetMapping("/questions/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.success(questionService.detail(id));
    }

    @PostMapping("/questions")
    public ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("提问成功，请等待管理员分派专家", questionService.create(body));
    }

    @PostMapping("/questions/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("批量删除完成", questionService.batchDelete(ids(body.get("ids"))));
    }

    @PostMapping("/questions/{id}/update")
    public ApiResponse<Void> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        questionService.update(id, body);
        return ApiResponse.message("保存成功");
    }

    @PostMapping("/questions/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        questionService.delete(id);
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/questions/{id}/assign")
    public ApiResponse<Void> assign(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        questionService.assign(id, body);
        return ApiResponse.message("分派成功");
    }

    @PostMapping("/questions/{id}/accept")
    public ApiResponse<Void> accept(@PathVariable Long id) {
        questionService.accept(id);
        return ApiResponse.message("已接收，请处理");
    }

    @PostMapping("/questions/{id}/reject")
    public ApiResponse<Void> reject(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        questionService.reject(id, body);
        return ApiResponse.message("已拒收，问题回到待分配");
    }

    @PostMapping("/questions/{id}/request-supplement")
    public ApiResponse<Void> requestSupplement(@PathVariable Long id,
                                               @RequestBody Map<String, Object> body) {
        questionService.requestSupplement(id, body);
        return ApiResponse.message("已通知提问人补充材料");
    }

    @PostMapping("/questions/{id}/reply")
    public ApiResponse<Void> reply(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        questionService.reply(id, body);
        return ApiResponse.message("答复已发布");
    }

    @PostMapping("/questions/{id}/supplement")
    public ApiResponse<Void> supplement(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        questionService.supplement(id, body);
        return ApiResponse.message("补充材料已提交");
    }

    @PostMapping("/questions/{id}/confirm")
    public ApiResponse<Void> confirm(@PathVariable Long id) {
        questionService.confirm(id);
        return ApiResponse.message("问题已确认解决");
    }

    @PostMapping("/questions/{id}/toggle-public")
    public ApiResponse<Void> togglePublic(@PathVariable Long id,
                                          @RequestBody Map<String, Object> body) {
        questionService.togglePublic(id, body);
        return ApiResponse.message("公开状态已更新");
    }

    /** 请求体中的数字可能是 Integer，统一转为 Long */
    private static List<Long> ids(Object raw) {
        List<Long> ids = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Number n) {
                    ids.add(n.longValue());
                }
            }
        }
        return ids;
    }
}
