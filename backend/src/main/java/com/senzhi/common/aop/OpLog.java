package com.senzhi.common.aop;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注关键业务操作，由 OpLogAspect 通过 Spring AOP 写入操作日志。
 * 用在 Service 的公开方法上，value 为操作说明（不要写入口令、密钥或精确位置）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface OpLog {

    /** 操作说明，如“发布调查任务” */
    String value();

    /** 业务类型，如 TASK、POST、USER */
    String bizType();
}
