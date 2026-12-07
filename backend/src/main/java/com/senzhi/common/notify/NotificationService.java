package com.senzhi.common.notify;

import com.senzhi.common.auth.Current;
import com.senzhi.common.response.PageResult;
import com.senzhi.common.util.BatchResult;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.Map;

/**
 * 站内通知：各业务模块在关键节点调用 send()，通知真实落库并区分已读/未读。
 */
@Service
public class NotificationService {

    private final NotificationMapper mapper;

    public NotificationService(NotificationMapper mapper) {
        this.mapper = mapper;
    }

    /** 给指定用户发送通知；sender 为 null 表示系统通知 */
    public void send(Long receiverId, Long senderId, String bizType, Long bizId, String content) {
        if (receiverId == null || content == null || content.isBlank()) {
            return;
        }
        Notification n = new Notification();
        n.setReceiverId(receiverId);
        n.setSenderId(senderId);
        n.setBizType(bizType);
        n.setBizId(bizId);
        n.setContent(content.length() > 500 ? content.substring(0, 500) : content);
        n.setIsRead(0);
        n.setCreatedAt(new Date());
        n.setIsDeleted(0);
        mapper.insert(n);
    }

    public long unreadCount(Long userId) {
        return userId == null ? 0 : mapper.countUnread(userId);
    }

    public PageResult<Map<String, Object>> page(Map<String, Object> p, Long userId) {
        return PageResult.of(p, () -> mapper.count(p, userId), page -> mapper.page(p, userId));
    }

    public void markRead(Long id, Long userId) {
        mapper.markRead(id, userId);
    }

    public void markAllRead(Long userId) {
        mapper.markAllRead(userId);
    }

    /** 只能删除发给本人的通知 */
    public BatchResult batchDelete(java.util.List<Long> ids) {
        Long me = Current.require().getId();
        return BatchResult.run(ids, id -> {
            if (id == null) {
                return "编号无效";
            }
            mapper.logicDelete(id, me);
            return null;
        });
    }
}
