package com.senzhi.identify.entity;

import lombok.Data;

import java.util.Date;

/** 专家复核记录：与机器识别结果分别保存，保留处理人、时间与意见 */
@Data
public class Verification {

    private Long id;
    private String targetType;
    private Long targetId;
    private Long expertId;
    private String conclusion;
    private Long speciesId;
    private String opinion;
    private Date createdAt;
}
