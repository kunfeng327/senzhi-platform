package com.senzhi.common.notify;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.common.util.Queries;
import com.senzhi.common.auth.Current;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/** 站内通知（/api/notifications）：只对通知接收人本人可见 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> page(HttpServletRequest request) {
        return ApiResponse.success(service.page(Queries.params(request), Current.require().getId()));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Object>> unread() {
        Long count = service.unreadCount(Current.require().getId());
        return ApiResponse.success(Map.of("count", count));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Void> read(@PathVariable Long id) {
        service.markRead(id, Current.require().getId());
        return ApiResponse.message("已标记为已读");
    }

    @PostMapping("/read-all")
    public ApiResponse<Void> readAll() {
        service.markAllRead(Current.require().getId());
        return ApiResponse.message("全部已读");
    }

    @PostMapping("/{id}/delete")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        service.batchDelete(List.of(id));
        return ApiResponse.message("删除成功");
    }

    @PostMapping("/batch-delete")
    public ApiResponse<BatchResult> batchDelete(@RequestBody Map<String, List<Long>> body) {
        return ApiResponse.success("批量删除完成", service.batchDelete(body.get("ids")));
    }
}
