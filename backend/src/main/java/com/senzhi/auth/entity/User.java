package com.senzhi.auth.entity;

import lombok.Data;

import java.util.Date;
import java.util.List;

/** 用户账号：只保存密码摘要，不保存明文 */
@Data
public class User {

    private Long id;
    private String username;
    private String passwordHash;
    private String realName;
    private String email;
    private String phone;
    private String status;
    private Long orgId;
    private String securityQuestion;
    private String securityAnswerHash;
    private Date createdAt;
    private Date updatedAt;
    private Integer isDeleted;

    /** 角色编码列表（非数据库字段） */
    private List<String> roleCodes;
}
