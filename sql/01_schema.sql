-- ------------------------------------------------------------
-- 森知野生动植物识别与知识服务平台  数据库建表脚本
-- MySQL 8.0+  utf8mb4
-- 通用字段：id / created_at / updated_at / is_deleted
-- 执行方式：mysql -uroot -p123456 < 01_schema.sql
-- ------------------------------------------------------------

DROP DATABASE IF EXISTS senzhi;
CREATE DATABASE senzhi DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE senzhi;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ============================================================
-- M1 账号、角色、文件、日志
-- ============================================================

CREATE TABLE role (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    code          VARCHAR(32) NOT NULL UNIQUE COMMENT '角色编码',
    name          VARCHAR(32) NOT NULL COMMENT '角色名称',
    is_super      TINYINT NOT NULL DEFAULT 0 COMMENT '是否超级管理员',
    data_scope    VARCHAR(32) NOT NULL COMMENT '数据范围：SELF/ORG/ALL',
    remark        VARCHAR(255),
    is_deleted    TINYINT NOT NULL DEFAULT 0
) COMMENT '角色';

CREATE TABLE user (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
    username            VARCHAR(32) NOT NULL UNIQUE,
    password_hash       VARCHAR(60) NOT NULL COMMENT 'BCrypt 摘要',
    real_name           VARCHAR(32) NOT NULL,
    email               VARCHAR(64),
    phone               VARCHAR(20),
    status              VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    org_id              BIGINT COMMENT '所属单位',
    security_question   VARCHAR(128) NOT NULL COMMENT '重置密码问题',
    security_answer_hash VARCHAR(60) NOT NULL,
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted          TINYINT NOT NULL DEFAULT 0,
    KEY idx_user_org (org_id)
) COMMENT '用户';

CREATE TABLE user_role (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id     BIGINT NOT NULL,
    role_id     BIGINT NOT NULL,
    granted_by  BIGINT COMMENT '授权操作人',
    granted_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_role (user_id, role_id)
) COMMENT '用户角色，授权变更须记录操作人与时间';

CREATE TABLE attachment (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    stored_name    VARCHAR(64) NOT NULL UNIQUE COMMENT '服务端生成的文件名',
    original_name  VARCHAR(255) NOT NULL,
    path           VARCHAR(255) NOT NULL,
    media_type     VARCHAR(16) NOT NULL COMMENT 'IMAGE/AUDIO/DOC',
    content_type   VARCHAR(64) NOT NULL,
    size           BIGINT NOT NULL,
    uploader_id    BIGINT,
    visibility     VARCHAR(16) NOT NULL DEFAULT 'PRIVATE' COMMENT 'PUBLIC/PRIVATE',
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted     TINYINT NOT NULL DEFAULT 0
) COMMENT '上传文件';

CREATE TABLE file_relation (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    biz_type      VARCHAR(32) NOT NULL COMMENT 'POST/QUESTION/REPLY/SORTIE/EXPERT_PROFILE',
    biz_id        BIGINT NOT NULL,
    attachment_id BIGINT NOT NULL,
    KEY idx_biz (biz_type, biz_id)
) COMMENT '文件与业务对象的关联';

CREATE TABLE operation_log (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    operator_id    BIGINT COMMENT '实际登录账号',
    operator_name  VARCHAR(32),
    exec_identity  VARCHAR(32) COMMENT '执行身份：角色编码',
    action         VARCHAR(64) NOT NULL COMMENT '操作类型',
    biz_type       VARCHAR(32) NOT NULL COMMENT '业务类型',
    target_id      BIGINT,
    detail         VARCHAR(1000) COMMENT '不记录密码、密钥、精确位置',
    result         VARCHAR(16) NOT NULL COMMENT 'SUCCESS/FAIL',
    affected_count INT NOT NULL DEFAULT 0,
    fail_count     INT NOT NULL DEFAULT 0 COMMENT '批量操作失败项数',
    ip             VARCHAR(64),
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    archived       TINYINT NOT NULL DEFAULT 0 COMMENT '删除表示归档，保留审计依据',
    KEY idx_log_time (created_at),
    KEY idx_log_user (operator_id),
    KEY idx_log_biz (biz_type, target_id)
) COMMENT '关键业务操作日志';

-- ============================================================
-- M3 物种、分类、知识关系、样本、收藏
-- ============================================================

CREATE TABLE taxon (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    parent_id       BIGINT COMMENT '为空表示界',
    name            VARCHAR(64) NOT NULL,
    scientific_name VARCHAR(128),
    taxon_rank      VARCHAR(16) NOT NULL COMMENT 'KINGDOM/PHYLUM/CLASS/ORDER/FAMILY/GENUS/SPECIES',
    source          VARCHAR(128) COMMENT '分类体系来源',
    sort            INT NOT NULL DEFAULT 0,
    species_id      BIGINT COMMENT '叶节点关联的真实物种ID',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted      TINYINT NOT NULL DEFAULT 0,
    KEY idx_taxon_parent (parent_id)
) COMMENT '生物分类节点，结构为树不得成环';

CREATE TABLE species (
    id                 BIGINT PRIMARY KEY AUTO_INCREMENT,
    species_no         VARCHAR(32) NOT NULL UNIQUE COMMENT '物种编号，图鉴与样本共用',
    taxon_id           BIGINT NOT NULL,
    category           VARCHAR(16) NOT NULL COMMENT 'ANIMAL/PLANT',
    name               VARCHAR(64) NOT NULL,
    scientific_name    VARCHAR(128) NOT NULL,
    habitat            VARCHAR(255),
    features           TEXT COMMENT '形态特征',
    description        TEXT,
    protection_level   VARCHAR(64) COMMENT '保护等级，须有明确来源',
    protection_source  VARCHAR(255),
    source             VARCHAR(255) COMMENT '资料来源',
    status             VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PENDING/PUBLISHED/DISABLED',
    maintainer_id      BIGINT,
    image_attachment_id BIGINT,
    created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted         TINYINT NOT NULL DEFAULT 0,
    KEY idx_species_taxon (taxon_id),
    KEY idx_species_cat (category, status)
) COMMENT '物种档案';

CREATE TABLE knowledge_entity (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    entity_type VARCHAR(32) NOT NULL COMMENT 'HABITAT/FOOD/BEHAVIOR/THREAT/GUIDE',
    name        VARCHAR(64) NOT NULL,
    summary     VARCHAR(500),
    source      VARCHAR(255),
    is_deleted  TINYINT NOT NULL DEFAULT 0
) COMMENT '知识实体';

CREATE TABLE knowledge_relation (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    subject_type VARCHAR(16) NOT NULL COMMENT 'SPECIES/ENTITY',
    subject_id   BIGINT NOT NULL,
    relation_type VARCHAR(32) NOT NULL COMMENT 'BELONGS_TO/HABITAT/FOOD/PREDATES/RELATED',
    object_type  VARCHAR(16) NOT NULL,
    object_id    BIGINT NOT NULL,
    source       VARCHAR(255),
    status       VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PENDING/PUBLISHED',
    is_deleted   TINYINT NOT NULL DEFAULT 0,
    KEY idx_rel_subject (subject_type, subject_id),
    KEY idx_rel_object (object_type, object_id)
) COMMENT '知识关系三元组';

CREATE TABLE favorite (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id    BIGINT NOT NULL,
    species_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_favorite (user_id, species_id)
) COMMENT '物种收藏';

CREATE TABLE species_sample (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    sample_no      VARCHAR(32) NOT NULL UNIQUE,
    attachment_id  BIGINT NOT NULL UNIQUE COMMENT '一份媒体对应一条样本',
    species_id     BIGINT COMMENT '为空表示待鉴定',
    media_type     VARCHAR(16) NOT NULL COMMENT 'IMAGE/AUDIO',
    observation_id BIGINT COMMENT '来源观察记录',
    work_area_id   BIGINT,
    org_id         BIGINT,
    creator_id     BIGINT,
    collected_at   DATETIME,
    source         VARCHAR(16) NOT NULL DEFAULT 'MANUAL' COMMENT 'IDENTIFY/OBSERVE/MANUAL/TASK',
    review_status  VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PENDING/PUBLISHED/REJECTED',
    description    VARCHAR(500),
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted     TINYINT NOT NULL DEFAULT 0,
    KEY idx_sample_species (species_id, media_type),
    KEY idx_sample_obs (observation_id),
    KEY idx_sample_area (work_area_id)
) COMMENT '物种样本，附件唯一关联避免重复计数';

CREATE TABLE species_change (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    species_id     BIGINT NOT NULL,
    proposer_id    BIGINT NOT NULL COMMENT '提交建议的专家',
    field_name     VARCHAR(64) NOT NULL,
    old_value      TEXT,
    new_value      TEXT,
    reason         VARCHAR(500),
    status         VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    review_opinion VARCHAR(500),
    reviewer_id    BIGINT,
    reviewed_at    DATETIME,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted     TINYINT NOT NULL DEFAULT 0,
    KEY idx_change_status (status)
) COMMENT '物种资料修改建议';

-- ============================================================
-- M2 识图、知音、观察记录、专家复核
-- ============================================================

CREATE TABLE identify_task (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_no       VARCHAR(32) NOT NULL UNIQUE,
    user_id       BIGINT NOT NULL,
    task_type     VARCHAR(16) NOT NULL COMMENT 'ANIMAL/PLANT/INDIVIDUAL/COUNT/AUDIO',
    attachment_id BIGINT NOT NULL,
    mode          VARCHAR(16) NOT NULL DEFAULT 'SIMULATED' COMMENT 'SIMULATED/REAL',
    status        VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RUNNING/SUCCESS/FAILED',
    request_time  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finish_time   DATETIME,
    error_msg     VARCHAR(500),
    review_status VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/REQUESTED/CONFIRMED/NEED_MATERIAL/UNCERTAIN 专家复核状态',
    review_request VARCHAR(500) COMMENT '申请专家复核时填写的观察背景',
    is_deleted    TINYINT NOT NULL DEFAULT 0,
    KEY idx_task_user (user_id, status)
) COMMENT '图像与声音识别任务';

CREATE TABLE identify_result (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id      BIGINT NOT NULL,
    rank_no      INT NOT NULL,
    species_id   BIGINT COMMENT '候选物种，关联图鉴编号',
    individual_no VARCHAR(32) COMMENT '个体比对返回的样本库个体编号',
    target_count INT COMMENT '无人机计数返回的目标数量',
    boxes        VARCHAR(1000) COMMENT '计数矩形框坐标 JSON：[{x,y,w,h}]',
    score        DECIMAL(5,4) NOT NULL COMMENT '示例置信度 0-1',
    label        VARCHAR(128),
    result_source VARCHAR(128) NOT NULL COMMENT '结果来源',
    KEY idx_result_task (task_id, rank_no)
) COMMENT '识别结果';

CREATE TABLE observation (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    observe_no      VARCHAR(32) NOT NULL UNIQUE,
    user_id         BIGINT NOT NULL COMMENT '记录人',
    org_id          BIGINT,
    task_id         BIGINT,
    work_area_id    BIGINT,
    zone_id         BIGINT,
    point_id        BIGINT,
    plan_version    INT,
    species_id      BIGINT COMMENT '为空表示待鉴定',
    tentative_name  VARCHAR(64) COMMENT '暂定名',
    observe_date    DATE NOT NULL,
    habitat         VARCHAR(64),
    quantity        INT NOT NULL DEFAULT 1,
    behavior        VARCHAR(255),
    description     VARCHAR(1000),
    longitude       DECIMAL(10,6),
    latitude        DECIMAL(10,6),
    coord_sys       VARCHAR(16) NOT NULL DEFAULT 'WGS84',
    location_source VARCHAR(16) NOT NULL COMMENT 'GPS/MAP/MANUAL/SIMULATED',
    accuracy_m      DECIMAL(8,1),
    located_at      DATETIME,
    manual_reason   VARCHAR(255) COMMENT '人工补位原因',
    status          VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/SUBMITTED/NEED_FIX/APPROVED',
    review_comment  VARCHAR(500),
    public_scope    VARCHAR(16) NOT NULL DEFAULT 'FUZZY' COMMENT 'FUZZY/PRECISE/PRIVATE',
    identify_task_id BIGINT COMMENT '来源识别任务',
    review_status  VARCHAR(16) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/REQUESTED/CONFIRMED/NEED_MATERIAL/UNCERTAIN',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted      TINYINT NOT NULL DEFAULT 0,
    KEY idx_obs_user (user_id, status),
    KEY idx_obs_species (species_id, status),
    KEY idx_obs_area (work_area_id),
    KEY idx_obs_task (task_id)
) COMMENT '观察记录';

CREATE TABLE observation_attachment (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    observation_id BIGINT NOT NULL,
    sample_id      BIGINT NOT NULL,
    KEY idx_obs_att (observation_id)
) COMMENT '观察与样本关联，同一附件多次关联不重复计样本';

CREATE TABLE verification (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    target_type VARCHAR(16) NOT NULL COMMENT 'IDENTIFY/OBSERVATION',
    target_id   BIGINT NOT NULL,
    expert_id   BIGINT NOT NULL,
    conclusion  VARCHAR(16) NOT NULL COMMENT 'CONFIRMED/NEED_MATERIAL/UNCERTAIN',
    species_id  BIGINT COMMENT '专家结论物种',
    opinion     VARCHAR(1000),
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ver_target (target_type, target_id)
) COMMENT '专家复核记录，不覆盖原识别结果';

-- ============================================================
-- M4 知道问答、专家、通知
-- ============================================================

CREATE TABLE qa_topic (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    topic      VARCHAR(32) NOT NULL COMMENT 'SPECIES/IMAGE/OBSERVE/PLATFORM',
    keywords   VARCHAR(255) NOT NULL COMMENT '匹配关键词，逗号分隔',
    question   VARCHAR(255) NOT NULL,
    answer     TEXT NOT NULL,
    species_id BIGINT COMMENT '关联物种',
    entity_id  BIGINT COMMENT '关联知识实体（指南）',
    is_deleted TINYINT NOT NULL DEFAULT 0
) COMMENT '问答样例';

CREATE TABLE chat_session (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id    BIGINT NOT NULL,
    title      VARCHAR(128) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted TINYINT NOT NULL DEFAULT 0,
    KEY idx_session_user (user_id)
) COMMENT '问答会话';

CREATE TABLE chat_message (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id  BIGINT NOT NULL,
    role        VARCHAR(16) NOT NULL COMMENT 'USER/ASSISTANT',
    content     TEXT NOT NULL,
    answer_mode VARCHAR(32) COMMENT 'RULE_MATCH/SPECIES_MATCH/NO_MATCH 模拟模式',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_msg_session (session_id)
) COMMENT '会话消息';

CREATE TABLE answer_reference (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    message_id  BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL COMMENT 'SPECIES/ENTITY/GUIDE',
    target_id   BIGINT NOT NULL,
    note        VARCHAR(255),
    KEY idx_ref_message (message_id)
) COMMENT '问答引用，须指向真实条目';
ALTER TABLE answer_reference ADD CONSTRAINT uk_ref UNIQUE (message_id, target_type, target_id);

CREATE TABLE expert_profile (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id             BIGINT NOT NULL UNIQUE,
    direction           VARCHAR(64) NOT NULL COMMENT '专业方向：植物/鸟类/兽类…',
    bio                 VARCHAR(500),
    proof_attachment_id BIGINT,
    status              VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    review_opinion      VARCHAR(500),
    reviewer_id         BIGINT,
    reviewed_at         DATETIME,
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted          TINYINT NOT NULL DEFAULT 0
) COMMENT '专家申请与认证';

CREATE TABLE expert_question (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_no    VARCHAR(32) NOT NULL UNIQUE,
    user_id        BIGINT NOT NULL COMMENT '提问人',
    expert_id      BIGINT COMMENT '受理专家',
    direction      VARCHAR(64) COMMENT '专业方向',
    title          VARCHAR(128) NOT NULL,
    background     TEXT,
    species_id     BIGINT,
    observation_id BIGINT,
    status         VARCHAR(20) NOT NULL DEFAULT 'WAIT_ASSIGN' COMMENT 'WAIT_ASSIGN/WAIT_ACCEPT/PROCESSING/WAIT_SUPPLEMENT/ANSWERED/CLOSED',
    is_public      TINYINT NOT NULL DEFAULT 0,
    chat_message_id BIGINT COMMENT '由智能问答转接时带入的原问题',
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted     TINYINT NOT NULL DEFAULT 0,
    KEY idx_q_status (status),
    KEY idx_q_expert (expert_id, status),
    KEY idx_q_user (user_id)
) COMMENT '专家问题';

CREATE TABLE expert_reply (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    question_id BIGINT NOT NULL,
    author_id   BIGINT NOT NULL,
    reply_type  VARCHAR(16) NOT NULL COMMENT 'REPLY/SUPPLEMENT/REQUEST',
    content     TEXT NOT NULL,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_reply_question (question_id)
) COMMENT '专家答复、补充材料说明与用户补充';

CREATE TABLE notification (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    receiver_id BIGINT NOT NULL,
    sender_id  BIGINT,
    biz_type   VARCHAR(32) COMMENT 'EXPERT_ASSIGN/SUPPLEMENT/REPLY/REVIEW/ACCEPT',
    biz_id     BIGINT,
    content    VARCHAR(500) NOT NULL,
    is_read    TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted TINYINT NOT NULL DEFAULT 0,
    KEY idx_notify_receiver (receiver_id, is_read)
) COMMENT '站内通知';

-- ============================================================
-- M5 社区、评论、点赞、举报、审核、公告
-- ============================================================

CREATE TABLE post (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    author_id      BIGINT NOT NULL,
    category       VARCHAR(16) NOT NULL COMMENT 'NOTE/SCIENCE/ID_HELP',
    title          VARCHAR(128) NOT NULL,
    content        TEXT NOT NULL,
    status         VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING/PUBLISHED/REJECTED/OFFLINE',
    observation_id BIGINT,
    pending_content TEXT COMMENT '修改后的待审核版本，不直接替换公开版本',
    pending_title  VARCHAR(128),
    has_pending    TINYINT NOT NULL DEFAULT 0 COMMENT '已公开内容修改后待重新审核',
    review_opinion VARCHAR(500),
    published_at   DATETIME,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted     TINYINT NOT NULL DEFAULT 0,
    KEY idx_post_status (status, category),
    KEY idx_post_author (author_id)
) COMMENT '社区帖子';

CREATE TABLE comment (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    post_id    BIGINT NOT NULL,
    user_id    BIGINT NOT NULL,
    content    VARCHAR(500) NOT NULL,
    status     VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PUBLISHED/HIDDEN',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted TINYINT NOT NULL DEFAULT 0,
    KEY idx_comment_post (post_id)
) COMMENT '评论';

CREATE TABLE post_like (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    post_id    BIGINT NOT NULL,
    user_id    BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_post_like (post_id, user_id)
) COMMENT '点赞，同一用户对同一内容只保留一条有效点赞';

CREATE TABLE report (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    target_type    VARCHAR(16) NOT NULL COMMENT 'POST/COMMENT',
    target_id      BIGINT NOT NULL,
    reporter_id    BIGINT NOT NULL,
    reason         VARCHAR(500) NOT NULL,
    status         VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/HANDLED',
    handle_opinion VARCHAR(500),
    handler_id     BIGINT,
    handled_at     DATETIME,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_report_status (status)
) COMMENT '举报';

CREATE TABLE content_review (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    target_type VARCHAR(24) NOT NULL COMMENT 'POST/SPECIES_CHANGE/REPORT/EXPERT_PROFILE',
    target_id   BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    action      VARCHAR(16) NOT NULL COMMENT 'APPROVE/REJECT/OFFLINE',
    opinion     VARCHAR(500),
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_review_target (target_type, target_id)
) COMMENT '内容审核记录';

CREATE TABLE announcement (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    title        VARCHAR(128) NOT NULL,
    content      TEXT NOT NULL,
    created_by   BIGINT,
    published_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted   TINYINT NOT NULL DEFAULT 0
) COMMENT '平台公告';

-- ============================================================
-- M6 单位、项目、作业区、分区
-- ============================================================

CREATE TABLE organization (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    name       VARCHAR(64) NOT NULL UNIQUE,
    intro      VARCHAR(500),
    status     VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted TINYINT NOT NULL DEFAULT 0
) COMMENT '单位';

CREATE TABLE org_member (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    org_id     BIGINT NOT NULL,
    user_id    BIGINT NOT NULL,
    duty       VARCHAR(64) COMMENT '成员职责',
    status     VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_org_member (org_id, user_id)
) COMMENT '单位成员';

CREATE TABLE project (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_no  VARCHAR(32) NOT NULL UNIQUE,
    org_id      BIGINT NOT NULL,
    name        VARCHAR(64) NOT NULL,
    leader_id   BIGINT,
    description VARCHAR(500),
    start_date  DATE,
    end_date    DATE,
    status      VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/CLOSED',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted  TINYINT NOT NULL DEFAULT 0,
    KEY idx_project_org (org_id)
) COMMENT '调查项目';

CREATE TABLE project_member (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL,
    user_id    BIGINT NOT NULL,
    UNIQUE KEY uk_project_member (project_id, user_id)
) COMMENT '项目成员';

CREATE TABLE work_area (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    area_no          VARCHAR(32) NOT NULL UNIQUE,
    org_id           BIGINT NOT NULL,
    name             VARCHAR(64) NOT NULL,
    habitat          VARCHAR(64),
    key_species      VARCHAR(255),
    region           VARCHAR(64) COMMENT '行政区划',
    center_lng       DECIMAL(10,6) NOT NULL,
    center_lat       DECIMAL(10,6) NOT NULL,
    boundary_type    VARCHAR(16) NOT NULL COMMENT 'RECT/CIRCLE/POLYGON',
    boundary         VARCHAR(2000) NOT NULL COMMENT 'RECT: [[lng,lat]x2角点] CIRCLE: {center:[lng,lat],radius:m} POLYGON: [[lng,lat]…]',
    boundary_version INT NOT NULL DEFAULT 1,
    status           VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED',
    manager_id       BIGINT,
    description      VARCHAR(500),
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted       TINYINT NOT NULL DEFAULT 0,
    KEY idx_area_org (org_id)
) COMMENT '作业区（测区）';

CREATE TABLE area_zone (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    zone_no          VARCHAR(32) NOT NULL UNIQUE,
    area_id          BIGINT NOT NULL COMMENT '父作业区',
    name             VARCHAR(64) NOT NULL,
    boundary_type    VARCHAR(16) NOT NULL COMMENT 'RECT/CIRCLE/POLYGON',
    boundary         VARCHAR(2000) NOT NULL,
    boundary_version INT NOT NULL DEFAULT 1,
    manager_id       BIGINT,
    status           VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted       TINYINT NOT NULL DEFAULT 0,
    KEY idx_zone_area (area_id)
) COMMENT '作业分区，须完全位于父作业区内';

CREATE TABLE area_boundary_version (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    area_type   VARCHAR(16) NOT NULL COMMENT 'AREA/ZONE',
    area_ref_id BIGINT NOT NULL,
    version     INT NOT NULL,
    boundary    VARCHAR(2000) NOT NULL,
    changed_by  BIGINT,
    remark      VARCHAR(255),
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bv_ref (area_type, area_ref_id, version)
) COMMENT '边界版本，不覆盖已发布任务的计划快照';

-- ============================================================
-- M7 调查任务、计划、到达核验、架次、异常
-- ============================================================

CREATE TABLE field_task (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_no             VARCHAR(32) NOT NULL UNIQUE,
    project_id          BIGINT NOT NULL,
    area_id             BIGINT NOT NULL COMMENT '所属作业区，禁止脱离区域建任务',
    zone_id             BIGINT COMMENT '为空表示整个作业区',
    exec_type           VARCHAR(16) NOT NULL COMMENT 'GROUND/DRONE',
    target_species_id   BIGINT COMMENT '为空表示待鉴定',
    goal                VARCHAR(255),
    priority            VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'HIGH/NORMAL/LOW',
    start_time          DATETIME,
    end_time            DATETIME,
    leader_id           BIGINT,
    executor_id         BIGINT,
    exec_scope          VARCHAR(16) NOT NULL DEFAULT 'WHOLE' COMMENT 'WHOLE/ZONE/POLYGON',
    task_boundary       VARCHAR(2000) COMMENT 'exec_scope=POLYGON 时另绘制的多边形',
    material_requirement VARCHAR(500),
    status              VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/WAIT_ACCEPT/WAIT_START/IN_PROGRESS/WAIT_ACCEPTANCE/NEED_FIX/COMPLETED/CANCELLED',
    plan_version        INT NOT NULL DEFAULT 0 COMMENT '当前计划版本，0 表示未发布',
    cancel_reason       VARCHAR(500),
    reject_reason       VARCHAR(500) COMMENT '作业人员拒收原因，由管理者重新分派',
    created_by          BIGINT,
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    is_deleted          TINYINT NOT NULL DEFAULT 0,
    KEY idx_task_area (area_id, status),
    KEY idx_task_executor (executor_id, status)
) COMMENT '调查任务';

CREATE TABLE task_plan_version (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id       BIGINT NOT NULL,
    version       INT NOT NULL,
    snapshot      MEDIUMTEXT NOT NULL COMMENT '发布时锁定的区域边界、点位、要求与区域版本 JSON',
    published_by  BIGINT,
    published_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_task_version (task_id, version)
) COMMENT '任务计划快照';

CREATE TABLE task_point (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id     BIGINT NOT NULL,
    point_type  VARCHAR(16) NOT NULL DEFAULT 'VISIT' COMMENT 'VISIT/TAKEOFF/LINE',
    name        VARCHAR(32) NOT NULL,
    seq         INT NOT NULL DEFAULT 1,
    longitude   DECIMAL(10,6),
    latitude    DECIMAL(10,6),
    line_coords VARCHAR(2000) COMMENT 'LINE 样线坐标串 [[lng,lat]…]',
    must_arrive TINYINT NOT NULL DEFAULT 1,
    arrive_radius INT NOT NULL DEFAULT 100 COMMENT '到达半径 30-300 米',
    min_photos  INT NOT NULL DEFAULT 1 COMMENT '最低照片数 0-20',
    min_audios  INT NOT NULL DEFAULT 0,
    note        VARCHAR(255),
    is_deleted  TINYINT NOT NULL DEFAULT 0,
    KEY idx_point_task (task_id, seq)
) COMMENT '计划走查点、无人机起降点与样线';

CREATE TABLE point_visit (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id        BIGINT NOT NULL,
    point_id       BIGINT NOT NULL,
    user_id        BIGINT NOT NULL,
    longitude      DECIMAL(10,6) NOT NULL,
    latitude       DECIMAL(10,6) NOT NULL,
    accuracy_m     DECIMAL(8,1),
    located_at     DATETIME,
    location_source VARCHAR(16) NOT NULL COMMENT 'GPS/MAP/MANUAL/SIMULATED',
    distance_m     DECIMAL(8,1) NOT NULL COMMENT '到计划点的距离',
    in_scope       TINYINT NOT NULL COMMENT '是否在任务范围内',
    arrived        TINYINT NOT NULL COMMENT '到达判定',
    manual_reason  VARCHAR(255),
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_visit_task (task_id, point_id)
) COMMENT '到达核验记录，原始实测与人工修正分别保留';

CREATE TABLE task_sortie (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    sortie_no   VARCHAR(32) NOT NULL UNIQUE,
    task_id     BIGINT NOT NULL,
    user_id     BIGINT NOT NULL,
    start_time  DATETIME,
    end_time    DATETIME,
    description VARCHAR(500),
    exception   VARCHAR(500),
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sortie_task (task_id)
) COMMENT '无人机巡查架次';

CREATE TABLE task_exception (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id     BIGINT NOT NULL,
    point_id    BIGINT,
    user_id     BIGINT NOT NULL,
    type        VARCHAR(16) NOT NULL COMMENT 'MANUAL/OUT_OF_SCOPE/SKIP',
    reason      VARCHAR(500) NOT NULL,
    status      VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    handler_id  BIGINT,
    opinion     VARCHAR(500),
    handled_at  DATETIME,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_exception_task (task_id, status)
) COMMENT '人工补位、越界采集、跳过点位的异常申请';

-- ============================================================
-- M8 成果验收
-- ============================================================

CREATE TABLE acceptance (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id    BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    conclusion VARCHAR(16) NOT NULL COMMENT 'PASS/RETURN',
    opinion    VARCHAR(1000),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_accept_task (task_id)
) COMMENT '成果验收记录，退回补正保留历史';

SET FOREIGN_KEY_CHECKS = 1;
