package com.senzhi.identify.entity;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 观察记录：species_id 为空表示待鉴定，identify_task_id 记录来源识别任务 */
@Data
public class Observation {

    private Long id;
    private String observeNo;
    private Long userId;
    private Long orgId;
    private Long taskId;
    private Long workAreaId;
    private Long zoneId;
    private Long pointId;
    private Long speciesId;
    private String tentativeName;
    private LocalDate observeDate;
    private String habitat;
    private Integer quantity;
    private String behavior;
    private String description;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String coordSys;
    private String locationSource;
    private BigDecimal accuracyM;
    private LocalDateTime locatedAt;
    private String manualReason;
    private String status;
    private String reviewComment;
    private String publicScope;
    private Long identifyTaskId;
    private String reviewStatus;
}
