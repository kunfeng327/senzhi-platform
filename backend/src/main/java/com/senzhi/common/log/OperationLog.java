package com.senzhi.common.log;

import lombok.Data;

/** 关键业务操作日志 */
@Data
public class OperationLog {

    private Long id;
    private Long operatorId;
    private String operatorName;
    private String execIdentity;
    private String action;
    private String bizType;
    private Long targetId;
    private String detail;
    private String result;
    private Integer affectedCount;
    private Integer failCount;
    private String ip;
    private java.util.Date createdAt;
    private Integer archived;
}
