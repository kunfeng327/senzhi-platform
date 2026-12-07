package com.senzhi.auth.entity;

import lombok.Data;

/** 角色：is_super=1 表示超级管理员，拥有全系统数据范围 */
@Data
public class Role {

    private Long id;
    private String code;
    private String name;
    private Integer isSuper;
    private String dataScope;
    private String remark;
    private Integer isDeleted;
}
