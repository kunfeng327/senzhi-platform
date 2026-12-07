package com.senzhi.expert.controller;

import com.senzhi.common.response.ApiResponse;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import com.senzhi.expert.service.ChatService;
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
 * 知道智能问答（/api/chat）：会话与提问。全部接口须登录，会话只对本人可见。
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/sessions")
    public ApiResponse<PageResult<Map<String, Object>>> sessions(HttpServletRequest request) {
        return ApiResponse.success(chatService.pageSessions(request));
    }

    @PostMapping("/sessions")
    public ApiResponse<Map<String, Object>> createSession(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("会话已创建", chatService.createSession(body));
    }

    @PostMapping("/sessions/batch-delete")
    public ApiResponse<BatchResult> batchDeleteSessions(@RequestBody Map<String, Object> body) {
        return ApiResponse.success("批量删除完成", chatService.batchDeleteSessions(ids(body.get("ids"))));
    }

    @PostMapping("/sessions/{id}/delete")
    public ApiResponse<Void> deleteSession(@PathVariable Long id) {
        chatService.deleteSession(id);
        return ApiResponse.message("删除成功");
    }

    @GetMapping("/sessions/{id}/messages")
    public ApiResponse<List<Map<String, Object>>> messages(@PathVariable Long id) {
        return ApiResponse.success(chatService.messages(id));
    }

    /** 单条消息（转专家提问时带入原问题） */
    @GetMapping("/messages/{id}")
    public ApiResponse<Map<String, Object>> message(@PathVariable Long id) {
        return ApiResponse.success(chatService.message(id));
    }

    @PostMapping("/ask")
    public ApiResponse<Map<String, Object>> ask(@RequestBody Map<String, Object> body) {
        return ApiResponse.success(chatService.ask(body));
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
