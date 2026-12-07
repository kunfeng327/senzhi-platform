package com.senzhi.identify.service;

import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.exception.BizException;
import com.senzhi.common.file.Attachment;
import com.senzhi.common.notify.NotificationService;
import com.senzhi.identify.mapper.VerificationMapper;
import org.springframework.stereotype.Service;

/**
 * 识图与观察记录共用的业务规则：附件可用性、专家通知。
 */
@Service
public class ModuleSupport {

    private final NotificationService notificationService;
    private final VerificationMapper verificationMapper;

    public ModuleSupport(NotificationService notificationService, VerificationMapper verificationMapper) {
        this.notificationService = notificationService;
        this.verificationMapper = verificationMapper;
    }

    /**
     * 识别与样本只接受本人上传的文件；公开文件任何人可用，管理员不受限制。
     */
    public void checkAttachmentUsable(Attachment attachment, LoginUser me) {
        boolean own = me.getId().equals(attachment.getUploaderId());
        if (!own && !me.isAdmin() && !"PUBLIC".equals(attachment.getVisibility())) {
            throw BizException.forbidden("只能使用本人上传的文件");
        }
    }

    /** 给全部专家角色用户各发一条站内通知 */
    public void notifyExperts(Long senderId, String bizType, Long bizId, String content) {
        for (Long expertId : verificationMapper.expertUserIds()) {
            if (!expertId.equals(senderId)) {
                notificationService.send(expertId, senderId, bizType, bizId, content);
            }
        }
    }
}
