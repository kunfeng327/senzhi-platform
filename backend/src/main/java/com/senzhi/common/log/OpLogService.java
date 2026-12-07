package com.senzhi.common.log;

import com.senzhi.common.auth.Current;
import com.senzhi.common.response.PageResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
public class OpLogService {

    private final OperationLogMapper mapper;

    public OpLogService(OperationLogMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * REQUIRES_NEW：业务事务回滚时失败日志仍能保存。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long operatorId, String operatorName, String execIdentity,
                       String action, String bizType, Long targetId, String detail,
                       String result, int affected, int fail) {
        OperationLog log = new OperationLog();
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setExecIdentity(execIdentity);
        log.setAction(action);
        log.setBizType(bizType);
        log.setTargetId(targetId);
        log.setDetail(detail == null ? null : detail.substring(0, Math.min(detail.length(), 1000)));
        log.setResult(result);
        log.setAffectedCount(affected);
        log.setFailCount(fail);
        log.setIp(Current.ip());
        log.setCreatedAt(new Date());
        log.setArchived(0);
        mapper.insert(log);
    }

    /** 业务代码需要补充说明时调用 */
    public void detail(String action, String bizType, Long targetId, String detail) {
        var me = Current.get();
        record(me == null ? null : me.getId(), me == null ? "SYSTEM" : me.getUsername(),
                me == null ? null : String.join(",", me.getRoles()),
                action, bizType, targetId, detail, "SUCCESS", 1, 0);
    }

    public PageResult<Map<String, Object>> page(Map<String, Object> p) {
        return PageResult.of(p, () -> mapper.count(p), page -> mapper.page(p));
    }

    public List<Map<String, Object>> bizLogs(String bizType, Long targetId, int limit) {
        return mapper.recent(bizType, targetId, limit);
    }

    /** 批量归档：已归档的记录视为不存在 */
    public com.senzhi.common.util.BatchResult archive(List<Long> ids) {
        return com.senzhi.common.util.BatchResult.run(ids, id -> {
            var me = Current.require();
            return mapper.archive(id, me.getId()) == 1 ? null : "日志不存在或已归档";
        });
    }
}
