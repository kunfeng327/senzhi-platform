package com.senzhi.identify.entity;

import lombok.Data;

import java.math.BigDecimal;

/** 识别结果：候选物种、个体编号、目标数量与矩形框按任务类型分别使用 */
@Data
public class IdentifyResult {

    private Long id;
    private Long taskId;
    private Integer rankNo;
    private Long speciesId;
    private String individualNo;
    private Integer targetCount;
    private String boxes;
    private BigDecimal score;
    private String label;
    private String resultSource;
}
