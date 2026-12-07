package com.senzhi.expert.entity;

import lombok.Data;

/** 问答样例：keywords 逗号分隔，匹配时逐个关键词判断 */
@Data
public class QaTopic {

    private Long id;
    private String topic;
    private String keywords;
    private String question;
    private String answer;
    private Long speciesId;
    private Long entityId;
}
