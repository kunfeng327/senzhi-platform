package com.senzhi.common.aop;

import com.senzhi.common.auth.Current;
import com.senzhi.common.auth.LoginUser;
import com.senzhi.common.util.BatchResult;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 关键业务操作日志切面：记录操作时间、实际登录账号、执行身份、目标对象与执行结果。
 */
@Aspect
@Component
public class OpLogAspect {

    private static final Logger log = LoggerFactory.getLogger(OpLogAspect.class);

    private final com.senzhi.common.log.OpLogService opLogService;

    public OpLogAspect(com.senzhi.common.log.OpLogService opLogService) {
        this.opLogService = opLogService;
    }

    @Around("@annotation(opLog)")
    public Object around(ProceedingJoinPoint jp, OpLog opLog) throws Throwable {
        LoginUser me = Current.get();
        Long targetId = findId(jp.getArgs());
        try {
            Object result = jp.proceed();
            int affected = 1;
            int fail = 0;
            if (result instanceof BatchResult br) {
                affected = br.getSuccess();
                fail = br.getFail();
            } else if (result instanceof Integer count) {
                affected = count;
            } else {
                Long resultId = findId(new Object[]{result});
                if (targetId == null) {
                    targetId = resultId;
                }
            }
            record(me, opLog, targetId, "SUCCESS", affected, fail, null);
            return result;
        } catch (RuntimeException ex) {
            record(me, opLog, targetId, "FAIL", 0, 0, ex.getMessage());
            throw ex;
        }
    }

    private void record(LoginUser me, OpLog opLog, Long targetId, String result,
                        int affected, int fail, String error) {
        try {
            String detail = opLog.value();
            if (error != null) {
                detail = detail + "：" + error;
            }
            opLogService.record(me == null ? null : me.getId(),
                    me == null ? "SYSTEM" : me.getUsername(),
                    me == null ? null : String.join(",", me.getRoles()),
                    opLog.value(), opLog.bizType(), targetId,
                    detail, result, affected, fail);
        } catch (RuntimeException ex) {
            log.warn("写操作日志失败: {}", ex.getMessage());
        }
    }

    private static Long findId(Object[] args) {
        if (args == null) {
            return null;
        }
        for (Object arg : args) {
            if (arg instanceof Long || arg instanceof Integer) {
                return ((Number) arg).longValue();
            }
            if (arg instanceof Map<?, ?> map && map.get("id") instanceof Number n) {
                return n.longValue();
            }
        }
        return null;
    }
}
