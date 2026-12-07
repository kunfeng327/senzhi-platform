# 任务书验收点核查

> 核查快照：2026-12-07 12:22（12:23 复核时又有新页面提交，已在表中注明）。各模块仍在并行开发，页面文件在持续增加，本表只反映该时刻仓库中的内容。
>
> 状态含义：
> - **已实现**：仓库中同时存在接口与页面代码，且经阅读代码确认逻辑（静态核对，本次未启动 Tomcat 运行验证）。
> - **部分**：核心逻辑已有，但有验收点要求的内容缺失，或只有接口没有对应页面。
> - **待集成验证**：接口已存在，但对应页面在快照时尚未提交到仓库，或无法仅凭代码确认。
> - **未实现**：快照时仓库中既无接口也无页面。
>
> 演示账号口令均为 `123456`（见 `sql/02_init_data.sql` 文件头说明）。账号与角色：
> `admin` 超级管理员、`manager` 系统管理员、`chenbai` 京城林业调查队（单位 1）单位管理者、
> `liuqing` 山地生态研究中心（单位 2）单位管理者、`baiyang` `kesong` 单位 1 作业人员、`zhuqing` 单位 2 作业人员、
> `sumulan` `wendjuan` `luxun` 专家、`zhoul` `wutai` `zhenglu` 注册用户。

## 一、账号、权限与公共规则

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 登录 / 注册 / 找回密码（密保问题） | 接口 `auth/controller/AuthController.java`（`/api/auth`，含 `register`、修改安全问题）、`auth/service/AuthService.java`（`resetPassword` 校验安全问题答案）、`common/util/PasswordUtil.java`；页面 `backend/src/main/webapp/login.jsp`（注册与找回表单带安全问题答案）、`mobile/pages/home/login.vue` | 游客打开 `/login.jsp`：注册新账号（填密保问题与答案）→ 退出 → 找回密码：输入用户名、问题答案与新密码 → 用新密码登录 | 已实现 |
| 六种角色权限与首页 | 角色 `sql/01_schema.sql` 的 `role` 表（6 条）；登录后按角色计算默认首页 `auth/service/AuthService.java` 的 `homeOf`；左侧功能树按角色显示 `common/web/Menus.java`；未登录访问受限 API 返回 401、受限页面跳登录 `common/auth/AuthInterceptor.java` | 依次用 `admin`、`manager`、`chenbai`、`baiyang`、`sumulan`、`zhoul` 登录，观察登录后跳转的首页与左侧菜单不同；用 `zhoul` 直接访问 `/pages/auth/users`，菜单中无此入口且接口返回 403 | 已实现 |
| 数据范围隔离（管理员 / 单位 / 本人） | `common/auth/LoginUser.java` 的 `scopeType`、`common/util/Queries.java` 的 `scoped`、`mapper/common/BaseSql.xml` 的 `scope` 片段；使用处如 `identify/service/ObservationService.java`、`community/service/PostService.java`、`species/service/SpeciesService.java`（我的样本）；归属校验 `common/auth/Current.java` 的 `requireOwner` | `chenbai` 打开“观察记录”，只看到单位 1 的记录；`baiyang` 只看到本人记录；`admin` 看到全部。`baiyang` 把地址栏中的记录 id 改成他人的，接口返回 403 | 已实现 |
| 统一列表规则（复选框、全选本页、批量删除逐条原因、分页、空数据） | 桌面组件 `static/js/sz-list.js`（全选本页、批量删除结果弹窗逐条列出失败原因、切页清空选择、“暂无数据”）；服务端 `common/util/BatchResult.java`；移动端 `mobile/components/sz-list/sz-list.vue` | `admin` 打开“知识维护”或“账号与权限”：勾选本页复选框 → 点表头全选 → 点“批量删除” → 弹窗列出成功数、失败数及每条失败原因；翻页或改筛选后提示选择已清空；输入不存在的关键词显示“暂无数据” | 已实现 |
| 单位间数据隔离 | `area/service/AreaService.java`、`OrganizationService.java`、`ProjectService.java`、`ZoneService.java`（可见范围：管理员全部、属于单位的用户看本单位）；项目不跨单位转移（`ProjectService` 注释与校验）；作业区、分区按 `org_id` 过滤 | `chenbai` 打开“单位与项目”“作业区”，只看到京城林业调查队的数据，看不到 `liuqing` 所在的山地生态研究中心的数据；`liuqing` 反之 | 已实现 |

## 二、识图知音与观察记录

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 模拟识别四类 + 声音辨识及“模拟结果”标注 | 接口 `identify/controller/IdentifyController.java`（`/api/identify/tasks`）；类型 动物 / 植物 / 个体比对 / 目标计数 / 声音 `identify/service/SimulateClient.java`（`TASK_TYPES`）、`IdentifyService.java`；每条结果来源标明“模拟结果”，模式 `SIMULATED`；页面 `static/js/identify/index.js` | `zhoul` 打开“识图识别”：分别上传动物照片、植物照片做识别；选择个体比对、目标计数；上传 WAV/MP3 做声音辨识。每个结果的来源都显示“模拟结果” | 已实现 |
| 模拟失败反馈 | `IdentifyService.java`（任务以 `FAILED` 落库并写入失败原因，不回滚）、`SimulateClient.java`（`FAIL_MESSAGE` 模拟接口超时）、重新提交接口 `POST /api/identify/tasks/{id}/resubmit` | `zhoul` 在识图页提交时勾选“模拟失败”：任务状态显示失败与原因“模拟接口超时…”，点“重新提交”后成功 | 已实现 |
| 观察记录 GPS / 地图 / 人工补位来源 | 接口 `identify/controller/ObservationController.java`（`/api/observations`，含 `from-identify`）；`identify/service/ObservationService.java`（`LOCATION_SOURCES` = GPS / MAP / MANUAL / SIMULATED，人工补位必填原因，不能带定位精度）；`common/util/GeoUtil.java`；地图取点 `static/js/sz-map.js`；桌面页面 `static/js/identify/observations.js`（位置来源可选 GPS / 地图选点 / 手工输入 / 测试模拟）、`static/js/identify/index.js`（识别结果转观察记录）；移动端 GPS 定位见 `mobile/pages/task/detail.vue`（任务打卡） | `zhoul` 打开“观察记录”新建：位置来源选“地图选点”在地图上取点；选“手工输入”填写经纬度并填写补位原因；选“GPS”并填定位精度。保存后列表的“位置来源”分别显示对应来源，手工输入的不会显示为 GPS | 待集成验证 |
| 专家复核不覆盖机器建议 | 接口 `POST /api/observations/review`、`GET /api/observations/review-queue`；`identify/service/ReviewService.java`（每次复核新增一条 `verification`，并发时只有先提交的生效）、`mapper/identify/VerificationMapper.xml`；申请复核 `POST /api/identify/tasks/{id}/request-review`、`POST /api/observations/{id}/request-review`；页面 `static/js/identify/index.js`（“请专家确认”）、`static/js/expert/questions.js`（待复核队列） | `zhoul` 在识图页对识别任务点“请专家确认”并填写观察背景 → `sumulan` 打开“专家工作台”的待复核队列，给出“确认 / 需补充材料 / 暂不能确定”及结论物种 → `zhoul` 回到该任务：原机器建议仍在识别结果中，复核历史多了一条 | 已实现 |
| 公开观察记录模糊位置 | 接口 `GET /api/observations/public`（`ObservationService.publicPage`，注释“不返回经纬度”）、`mapper/species/KnowledgeMapper.xml` 的 `publicObservations`（只取行政区，不取经纬度）；页面 `static/js/species/detail.js`、`static/js/species/samples.js` | 游客（不登录）打开“物种图鉴” → 银杏 → 公开观察记录：只显示行政区、日期、数量，没有经纬度 | 部分 |

说明：
- “观察记录位置来源”标为待集成验证：服务端四种来源的校验完整，桌面“观察记录”页脚本 `static/js/identify/observations.js` 在 12:23 复核时刚提交到仓库（快照时尚不存在），当时 `tests/js_check.sh` 对它报语法错误，应是仍在编写中，需等该模块完成后验证。移动端观察采集页（`pages/identify/observation` 等）尚未提交。
- 观察记录的申请复核入口在 `static/js/identify/observations.js`（同样待该模块完成后验证），复核队列与给出结论在识图页与专家工作台。
- “公开观察记录模糊位置”标为部分：公开数据通过**不返回坐标**保护位置（比模糊更严格），但 `public_scope` 的 `FUZZY` 与 `PRECISE` 两个取值在公开查询中没有区别，二者返回的内容相同。

## 三、知识、问答与专家

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 知识图谱 | 接口 `GET /api/species/{id}/graph`（`species/service/SpeciesService.java` 的 `graph`，节点与关系来自 `taxon`、`knowledge_relation` 等）；页面 `static/js/species/detail.js`、`static/js/species/common.js`（`V.graph`，ECharts） | 游客打开“物种图鉴” → 任意物种（如银杏）：关系图展示分类路径、生境、食物、相关物种、样本与公开观察，点击节点可跳转 | 已实现 |
| 问答模拟模式与转专家 | 接口 `expert/controller/ChatController.java`（`/api/chat`，`ask`）；`expert/service/ChatService.java`（三种模式 `SPECIES_MATCH` / `RULE_MATCH` / `NO_MATCH`，回答标注模拟结果，未匹配时给出“向专家提问”链接）；转专家带入原问题 `ExpertQuestionService.java`（`chatMessageId` 只能取本人会话）；页面 `static/js/qa/index.js`、`static/js/expert/index.js`、`static/js/expert/common.js` | `zhoul` 打开“智能问答”：问“银杏”（按物种匹配）；问样例中的关键词（按规则匹配）；问无关问题（未匹配）→ 点“向专家提问”，提问表单自动带入原问题 | 已实现 |
| 专家申请审核授权 | 接口 `expert/controller/ExpertController.java`（`/api/expert/apply`、`applications`、`applications/{id}/review`）；`expert/service/ExpertProfileService.java`（通过时授予 `EXPERT` 角色并写 `user_role.granted_by`，退回须填意见）；页面 `static/js/expert/apply.js`（菜单“专家申请”，含管理员审核列表） | `zhoul` 打开“专家申请”，上传证明材料提交 → `manager` 打开“专家申请”页的申请列表审核通过 → `zhoul` 重新登录后角色含“专家”，左侧出现“专家工作台” | 已实现 |
| 专家问答流转 | 接口 `ExpertController.java`（分派、接单、拒收、要求补充、答复、用户补充、确认、公开）；`ExpertQuestionService.java`（`WAIT_ASSIGN → WAIT_ACCEPT → PROCESSING ⇄ WAIT_SUPPLEMENT → ANSWERED → CLOSED`，带原状态条件更新防并发）；页面 `static/js/expert/question.js`、`static/js/expert/mine.js`、`static/js/expert/questions.js`（专家工作台，含分派） | `zhoul` 提交专家问题 → `manager` 在“专家工作台”分派给 `sumulan` → `sumulan` 接单、要求补充材料 → `zhoul` 在“我的提问”补充 → `sumulan` 答复 → `zhoul` 确认 | 已实现 |

说明：快照时 `static/js/expert/` 下有 `common.js`、`index.js`、`mine.js`、`question.js`、`questions.js`、`apply.js`，但没有“站内通知”的页面脚本 `notifications.js`，顶栏未读数跳转的“站内通知”页没有对应内容。

## 四、社区

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 社区发帖审核 | 接口 `community/controller/PostController.java`（`/api/community/posts`，`submit`）、`ReviewController.java`（`/api/community/pending`、`review`）；`community/service/PostService.java`、`ReviewService.java`（退回必须填写原因） | `zhoul` 写分享并提交（状态变为待审核）→ `manager` 在“内容审核”通过 → 游客在“社区交流”可见 | 待集成验证 |
| 公开后修改二次审核 | `community/service/PostService.java` 的 `update`：已公开帖子的修改写入 `pending_title` / `pending_content`，标记 `has_pending=1`，不替换公开版本；审核中不可再改 | `zhoul` 修改自己已公开的帖子 → 游客看到的仍是旧内容 → `manager` 审核通过后才更新 | 待集成验证 |
| 举报 | 接口 `community/controller/ReportController.java`（`/api/community/reports`，`{id}/handle`）；`community/service/ReportService.java`（处理结果通知举报人） | `zhoul` 举报一条帖子 → `manager` 处理并填写意见 → `zhoul` 收到站内通知 | 待集成验证 |
| 公告 | 接口 `community/controller/AnnouncementController.java`（`/api/community/announcements`，游客可浏览、仅管理员可维护）；首页展示 `common/web/HomeService.java`、`WEB-INF/views/pages/home/index.jsp` | 游客打开平台首页查看公告。快照时未找到管理员维护公告的桌面页面脚本，新增公告只能直接调用接口 | 待集成验证 |

说明：社区四项后端完整，但快照时 `static/js/community/` 目录下没有任何页面脚本，只有 `WEB-INF/views/pages/community/jsp-list.jsp`、`jsp-edit.jsp` 两个 JSP 练习页，故整体标为待集成验证。12:23 复核时出现了 `community/index.js`（社区交流），“我的分享”“内容审核”仍没有脚本。

## 五、单位、作业区与调查任务

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 边界校验与版本 | `common/util/GeoUtil.java`（`parseBoundary`、`validate`：坐标合法、半径范围等）；`area/service/AreaService.java`、`ZoneService.java`（每次变更追加 `area_boundary_version`，版本号自增）；接口 `area/controller/AreaController.java`、`ZoneController.java`；页面 `static/js/area/areas.js`、`static/js/area/area.js` | `chenbai` 打开“作业区” → 编辑“林地A”，重新绘制边界并保存 → 提示“边界变更已生成新版本”，版本号加 1，历史版本可查 | 已实现 |
| 分区包含与重叠 | `area/service/ZoneService.java`：`requireInside`（分区必须完全位于父作业区内）、`checkOverlap`（与现有分区最小距离为 0 视为重叠）；接口 `area/controller/ZoneController.java` | `chenbai` 在“林地A”下新建分区：画到作业区外 → 被拒绝；与现有分区重叠 → 返回“与现有分区…重叠，请确认后继续”，确认后才可保存 | 已实现 |
| 任务流转 | 接口 `task/controller/TaskController.java`（`/api/tasks`：发布、开始、提交、取消、验收）；`task/service/TaskService.java`（状态流转 `DRAFT → WAIT_START → IN_PROGRESS → WAIT_ACCEPTANCE → COMPLETED`，另有 `WAIT_ACCEPT`、`NEED_FIX`、`CANCELLED`）；页面 `static/js/task/index.js`、`task/my.js`、`task/detail.js` | `chenbai` 新建任务并发布 → `baiyang` 在“我的任务”查看并开始 → 提交成果 → `chenbai` 验收 | 已实现 |
| 计划快照 | `task/service/TaskService.java`（创建、修改、发布时把作业区边界、分区边界与点位写入 `task_plan_version`）、`mapper/task/TaskPlanMapper.xml`；`AreaService` 修改作业区边界不改动快照 | `chenbai` 发布任务 → 修改该作业区边界 → 再打开任务：任务使用的仍是发布时的边界（快照），版本列表可对照 | 已实现 |
| GPS 到达核验（精度 / 距离 / 重复） | 接口 `POST /api/tasks/{id}/checkin`；`task/service/TaskService.java` 的 `checkin`：精度须 ≤ 50 米，超出到达半径记为 `OUT_OF_RANGE`（仍记录），同人同点位 30 分钟内重复记为 `DUPLICATE`；页面 `static/js/task/common.js`、`task/detail.js`、`mobile/pages/task/index.vue` | `baiyang` 在任务详情选点位打卡：定位精度设为 80 米 → 提示精度不足；站在到达半径外 → 提示超出范围；成功后再打一次 → 提示 30 分钟内重复 | 已实现 |
| 成果上传与验收退回 | 接口 `POST /api/tasks/{id}/accept`、`GET /api/tasks/acceptance/pending`、`GET /api/tasks/{id}/acceptances`；`TaskService.java`（每次验收写入 `acceptance`，`PASS` / `RETURN`，历史保留；通过前必须有到达核验成功的记录）；页面 `static/js/task/acceptance.js` | `baiyang` 上传成果并提交 → `chenbai` 在“成果验收”退回并填写意见 → 任务回到需补正，`baiyang` 修改后重新提交 → `chenbai` 验收通过；验收历史两条都在 | 已实现 |

说明：快照时移动端任务相关页面有 `task/index.vue`、`task/my.vue`、`task/detail.vue`（含 GPS 定位打卡）、`task/acceptance.vue`，单位作业区只有 `area/orgs.vue`，作业区、分区与项目的移动端页面尚未提交。

## 六、统计分析（M8）

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 统计图表 | 接口 `statistics/controller/StatisticsController.java`（`/api/statistics`：`overview`、`trend`、`species-top`、`sample-stats`、`geo-dist`、`users`、`experts`、`tasks`、`areas`）、`statistics/service/StatisticsService.java`、`mapper/statistics/StatisticsMapper.xml`；页面 `static/js/statistics/overview.js`（菜单“统计分析 → 数据概览”） | `admin` 打开“数据概览”：顶部 9 张指标卡片；折线图切换近 7 / 30 / 90 天；样本媒体类型与观察状态饼图；物种观察排行 Top10；地图按作业区 / 行政区打点（圆随数量变化）；下方四个列表标签页。`chenbai` 再打开：只统计本单位数据，页面有提示 | 已实现 |
| 统计导出 | `GET /api/statistics/export?dataset=observations\|samples\|species\|users\|experts\|tasks\|areas`；CSV（UTF-8 BOM、附件下载），`dataset` 非法返回 400，写操作日志（`@OpLog(value="导出数据", bizType="统计")`） | `admin` 在每个列表标签页点右上角“导出 CSV”，浏览器下载文件，Excel 打开中文不乱码；手动访问 `dataset=xxx` 返回 400；`baiyang` 访问任一统计接口返回 403 | 已实现 |

说明：
- 规格中写作 `@OpLog(module="统计", operation="导出数据")`，但公共注解 `common/aop/OpLog.java` 的属性是 `value`（操作说明）与 `bizType`（业务类型），按实际注解写成 `@OpLog(value = "导出数据", bizType = "统计")`。
- 导出的观察记录不含经纬度；地理分布接口只返回作业区中心点。
- M8 的统计 SQL 已通过编译检查，但**未在数据库上实际执行**（原因见第三节“核查局限”）。

## 七、系统管理与课程技术点

| 验收点 | 实现位置 | 演示账号与操作步骤 | 状态 |
| --- | --- | --- | --- |
| 账号管理 | 接口 `auth/controller/UserController.java`（`/api/admin`：账号增删改、角色授权、重置密码）；`auth/service/UserService.java`（仅超级管理员可授予 `SUPER_ADMIN`，授权记录操作人与时间）；页面 `static/js/auth/users.js` | `manager` 打开“账号与权限”：新建账号并勾选角色 → 禁用一个账号 → 该账号登录被拒 → 重置密码。`manager` 尝试授予超级管理员被拒，`admin` 可以 | 已实现 |
| 操作日志 | AOP 切面 `common/aop/OpLogAspect.java`（`@Around("@annotation(opLog)")`，记录操作人、执行身份、结果、失败原因）、注解 `common/aop/OpLog.java`、表 `operation_log`；查询与归档 `common/log/OpLogService.java`；页面 `static/js/auth/logs.js` | `admin` 执行一次“导出数据”或删除一条记录 → 打开“操作日志”：能看到操作人、身份、业务类型、结果。`zhoul` 访问日志接口返回 403 | 已实现 |
| AOP 与事务 | `OpLogAspect.java`（Spring AOP 环绕通知）；各 Service 的 `@Transactional(rollbackFor = Exception.class)`，例如 `area/service/AreaService.java`、`community/service/PostService.java`、`expert/service/ExpertProfileService.java`、`task/service/TaskService.java` | `chenbai` 保存一个非法边界（或重复名称的单位）：接口报错后刷新列表，数据没有写入一半；操作日志中留有一条失败记录 | 已实现 |
| BCrypt | `common/util/PasswordUtil.java`（`BCrypt.hashpw` 存储摘要、`BCrypt.checkpw` 校验）；`user.password_hash`、`security_answer_hash` 均为 BCrypt 摘要 | 查看数据库 `user` 表：口令列是 `$2a$10$…` 形式的 60 位摘要，不是明文 | 已实现 |
| JSP 作用域与 JavaBean | `WEB-INF/views/common/head.jsp`（`<jsp:useBean id="menus" class="com.senzhi.common.web.Menus" scope="request"/>`）；`common/web/Menus.java`（JavaBean，左侧功能树）；request 作用域 `AuthInterceptor.postHandle`（放入 `me`）、session 作用域 `AuthService`（`userId`）、application 作用域 `JdbcObservationServlet`（`jdbcVisitCount`，在 `WEB-INF/views/jdbc/observations.jsp` 用 `applicationScope` 读取） | 任意登录用户打开桌面页面：左侧功能树由 `menus` 这个 JavaBean 按角色渲染；打开“JDBC 观察记录练习”，页面显示 application 作用域中的访问次数 | 已实现 |
| JDBC 练习页 | `common/jdbc/JdbcObservationServlet.java`、`JdbcObservationDao.java`（不经 MyBatis，用 `DataSource.getConnection()` 取连接后手写 `PreparedStatement` / `ResultSet`）、`JdbcObservation.java`（JavaBean）；映射 `WEB-INF/web.xml`（`/jdbc/observations/*`）；页面 `WEB-INF/views/jdbc/observations.jsp`、`jdbc/observation-form.jsp`；菜单“课程练习 → JDBC 观察记录练习” | 登录后打开“JDBC 观察记录练习”：查询、新增、编辑、删除观察记录；提交非法内容时回到表单并回显 | 已实现 |
| 移动端页面与触屏尺寸 | HBuilderX 工程 `mobile/`：`pages.json` 已登记 38 个页面路径；公共组件 `mobile/components/sz-list`、`sz-form`、`sz-map`、`sz-badge`，工具 `mobile/utils/*.js`；触屏尺寸 `mobile/App.vue`（按钮高 `68rpx`）、`sz-list.vue`（搜索框高 `68rpx`） | HBuilderX 运行到浏览器或模拟器：`zhoul` 登录 → 首页、图鉴、我的；`baiyang` 在“我的任务”打开任务详情，点“使用设备 GPS 定位”打卡。在手机宽度下按钮高度不小于 68rpx | 部分 |

说明：“移动端页面”标为部分——快照时 `mobile/pages/` 下只有 17 个页面文件（`home` 4 个、`species` 5 个、`task` 4 个、`auth` 3 个、`area` 1 个），`pages.json` 登记的 38 个中其余 21 个（识图、问答、专家、社区、作业区与分区、项目、移动端统计）尚未提交到仓库。

## 八、核查中发现的缺口

以下是需要集成人或各模块负责人确认的事项，按影响排序。

1. **本地数据库不是本项目结构，无法做运行验证。** 核查时本机 MySQL 的 `senzhi` 库里只有 15 张 `survey_*`、`sys_*` 表，没有 `user`、`observation`、`field_task` 等本项目表。因此本表全部是静态代码核对，统计 SQL 也没有实际执行过。集成前需要用 `sql/01_schema.sql` 与 `sql/02_init_data.sql` 重建数据库，再跑 `tests/smoke_test.py`。
2. **多个菜单项没有对应的页面脚本。** 快照时 `common/web/Menus.java` 中登记了、但 `static/js/` 下没有脚本的页面：
   `qa/detail`、`community/detail`、`community/mine`（我的分享）、`community/review`（内容审核）、`expert/notifications`（站内通知）。
   其中“内容审核”是社区验收演示的必经页面，缺失会卡住上表中社区各项的演示。另外，公告没有找到维护页面。
   12:23 复核时又出现了 `identify/observations.js` 与 `community/index.js`；前者当时未通过 `tests/js_check.sh` 的语法检查（应是正在编写），后者尚有“发帖 / 我的分享 / 内容审核”等页面未提交。
3. **移动端 21 个页面未提交**（见上一节）。移动端验收需要补齐后再验证。
4. **“数据概览”菜单没有限制角色。** `Menus.java` 中“统计分析 → 数据概览”未传角色参数，作业人员、专家、注册用户的左侧也会出现该入口，点进去只能看到“仅系统管理员与单位管理者可查看”的提示。接口层已返回 403，不泄漏数据；是否在菜单上隐藏由集成人决定（M8 按约定不修改公共代码）。
5. **公开观察记录的 `FUZZY` 与 `PRECISE` 没有区别。** 两种公开范围的记录在公开查询中都不返回坐标。这满足“不暴露精确位置”，但如果任务书要求“模糊位置”是显示一个偏移或取整后的位置，则需要 M2/M3 补充。
6. **分区重叠是“确认后可继续”而不是禁止。** `ZoneService.checkOverlap` 在带 `confirmOverlap=true` 时允许保存重叠分区。是否符合任务书对“重叠”的要求需确认。
7. **任务成果导出不支持 xlsx。** `TaskController` 的导出接口注释说明工程未集成 POI，`format=xlsx` 时同样导出 CSV。
8. **`tests/smoke_test.py` 没有覆盖统计模块。** 现有用例只覆盖图鉴、登录、账号、文件。建议集成时补 `/api/statistics/*` 的只读用例（管理员 200、单位管理者仅本单位、普通用户 403、非法 `dataset` 400）。
9. **`docs/CONVENTIONS.md` 的模块表给 M8 的前缀包含 `/api/acceptance`、`/api/export`**，而 M8 需求规格只要求 `/api/statistics`（导出为 `/api/statistics/export`）。成果验收接口目前由任务模块提供（`/api/tasks/acceptance/pending` 等），三个前缀是否需要统一由集成人决定。
