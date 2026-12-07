# 森知平台 开发约定

本文档是各业务模块共同遵守的约定。新增模块时先阅读本文，再参考 `species` 模块（图鉴）的写法。

## 1. 技术栈与结构

- 后端：Spring 5.3 + Spring MVC + MyBatis（SSM，XML 配置，非 Spring Boot），JDK 17，Tomcat 9，`javax.servlet`。
- 页面：JSP（统一骨架）+ 原生 JS 公共组件；移动端：uni-app（Vue 3，HBuilderX 工程）。
- 数据库：MySQL 8，库名 `senzhi`。建表脚本 `sql/01_schema.sql`，初始化数据 `sql/02_init_data.sql`（由 `tests/gen_seed.py` 生成）。

```text
backend/src/main/java/com/senzhi/<模块包>/
├── controller/   请求映射、参数绑定、返回 ApiResponse
├── service/      业务逻辑、权限校验、事务（@Transactional）
├── mapper/       MyBatis 接口（@Mapper）
└── entity/       实体类（Lombok @Data）
backend/src/main/resources/mapper/<模块包>/XxxMapper.xml
backend/src/main/webapp/static/js/<页面模块>/<页面>.js      桌面端页面脚本
mobile/pages/<页面模块>/<页面>.vue                          移动端页面（须在 pages.json 注册）
```

模块包与页面模块对应关系：

| 模块 | Java 包 | 前缀 | 桌面页面目录 | 移动页面目录 |
| --- | --- | --- | --- | --- |
| M1 账号权限 | `auth` | `/api/auth` `/api/admin` | `auth` `home` | `home` `auth` |
| M2 识图知音观察 | `identify` | `/api/identify` `/api/observations` | `identify` | `identify` |
| M3 物种知识 | `species` | `/api/species` | `species` | `species` |
| M4 问答专家通知 | `expert` | `/api/chat` `/api/expert` `/api/notifications` | `qa` `expert` | `qa` `expert` |
| M5 社区 | `community` | `/api/community` | `community` | `community` |
| M6 单位作业区 | `area` | `/api/organizations` `/api/projects` `/api/areas` | `area` | `area` |
| M7 调查任务 | `task` | `/api/tasks` | `task` | `task` |
| M8 验收统计 | `statistics` | `/api/statistics` `/api/acceptance` `/api/export` | `statistics` `task` | `statistics` `task` |

## 2. 公共类速查（包 `com.senzhi.common`）

| 类 | 用途 |
| --- | --- |
| `response.ApiResponse` | `success(data)`、`success(msg, data)`、`message(msg)`、`error(code,msg)` |
| `response.PageResult` | 分页结果 `{total,pageNum,pageSize,list}`；统一写法 `PageResult.of(p, () -> mapper.count(p), page -> mapper.page(p))` |
| `exception.BizException` | `badRequest(msg)`=400、`forbidden(msg)`=403、`notFound(msg)`=404、`conflict(msg)`=409；直接 `throw`，由全局处理器转成 JSON |
| `auth.Current` | `get()` 当前用户（游客 null）、`require()`（未登录抛 401）、`requireAdmin(msg)`、`requireRole(code,msg)`、`requireOwner(ownerId, orgId, msg)`、`check(bool, msg)` |
| `auth.LoginUser` | `getId()` `getOrgId()` `getUsername()` `getRoles()` `isSuper()` `isAdmin()` `isExpert()` `isOrgManager()` `isWorker()` `hasRole(code)` `scope(userCol, orgCol)` |
| `auth.Scope` / `BaseSql.scope` | 数据范围：ALL / ORG / SELF，见下文 |
| `auth.GuestAllowed` | 标在 Controller 方法上表示游客可访问；未标注的接口一律要求登录 |
| `util.Queries` | `params(request)` 把请求参数转成 Mapper 参数 `p`；`scoped(request, me, "t.user_id", "t.org_id")` 追加数据范围；`require(v,"字段")`、`optional(v,max,"字段")`、`longOf`、`intOf`、`doubleOf` |
| `util.BatchResult` | 批量操作：`BatchResult.run(ids, id -> 失败原因或 null)`，返回 `{success, fail, failures:[{id,reason}]}` |
| `util.GeoUtil` | `parseBoundary(json)`、`contains(boundary,lng,lat)`、`contains(outer,inner)`、`distance(lng1,lat1,lng2,lat2)` 米、`checkCoord(lng,lat)`、`bbox`、`offset` |
| `util.JsonUtil` | `toJson`、`parseObject`、`parseArray`、`toPoints` |
| `util.Nos` | `Nos.next("QT")` 生成业务编号 |
| `util.PasswordUtil` | BCrypt |
| `file.FileService` | `get(id)`、`find(id)`、`relate(bizType,bizId,ids)`、`relations(bizType,bizId)`、`decorate(rows,"stored_name","url")` 为查询结果补文件地址 |
| `aop.OpLog` | 标在 Service 公开方法上：`@OpLog(value="发布任务", bizType="TASK")`，切面自动写操作日志 |
| `log.OpLogService` | `detail(action,bizType,targetId,detail)` 补充日志；`bizLogs(bizType,targetId,limit)` 查某业务的历史 |
| `web.Menus` | 左侧菜单，新页面须在其中登记才会出现在功能树里 |

## 3. 后端写法

### 3.1 Controller

```java
@RestController
@RequestMapping("/api/tasks")
public class TaskController {
    private final TaskService service;
    public TaskController(TaskService service) { this.service = service; }

    @GetMapping                      // 列表：GET /api/tasks?pageNum=1&pageSize=10&kw=...
    public ApiResponse<PageResult<Map<String,Object>>> page(HttpServletRequest req) {
        return ApiResponse.success(service.page(req));
    }
    @PostMapping                     // 新增
    @PostMapping("/{id}/update")     // 修改
    @PostMapping("/{id}/delete")     // 单条删除
    @PostMapping("/batch-delete")    // 批量删除，请求体 {"ids":[1,2]}，返回 BatchResult
}
```

- 查询用 GET，写入用 POST（JSON 请求体，用 `Map<String,Object>` 接收）。
- 请求体里的数字可能是 Integer/Long/Double：用 `Queries.longOf(String.valueOf(body.get("x")), "字段")` 转换。
- 日期时间字符串格式统一 `yyyy-MM-dd HH:mm:ss`，解析用 `java.time.LocalDateTime.parse(s.replace(" ", "T"))`。

### 3.2 Mapper

接口加 `@Mapper`；多参数加 `@Param("p")`。XML 放 `resources/mapper/<模块包>/`。

```xml
<select id="page" resultType="map">
    SELECT t.*, u.real_name AS user_name
    FROM post t JOIN user u ON u.id = t.author_id
    WHERE t.is_deleted = 0
    <include refid="com.senzhi.common.mapper.BaseSql.kw"><property name="col" value="t.title"/></include>
    <if test="p.status != null">AND t.status = #{p.status}</if>
    <include refid="com.senzhi.common.mapper.BaseSql.scope"/>
    ORDER BY t.id DESC
    LIMIT #{p.offset}, #{p.limit}
</select>
```

- `resultType="map"` 的列表查询：返回字段为**数据库列名（下划线）**，前端按列名读取。
- `resultType="实体类"`：已开启驼峰映射（`created_at` → `createdAt`）。
- 分页参数由 `Queries.params(request)` 提供：`p.offset`、`p.limit`、`p.pageNum`、`p.pageSize`、`p.kw`。
- MySQL 保留字不能做列名（`rank`、`order`、`group`、`key` 等）。
- 一对一、一对多、多对多用 JOIN 或 `<collection>`/`<association>` 实现，至少体现一次。

### 3.3 Service

- 类上加 `@Service`，多表写操作加 `@Transactional(rollbackFor = Exception.class)`。
- 权限、数据归属、状态校验都在 Service 做，不信任前端参数。
- 关键操作加 `@OpLog`；批量方法也加，内部分项方法通过自调用不会重复记录。
- 删除有关联的数据：优先逻辑删除（`is_deleted=1`）；被引用时拒绝并说明原因。
- 失败原因用用户能看懂的中文，抛 `BizException`。

### 3.4 数据范围

`Queries.scoped(request, Current.require(), "t.user_id", "t.org_id")` 会按角色生成条件：
超级管理员/系统管理员看全部；单位管理者看本单位（`t.org_id = 本人单位`）；其余只看本人（`t.user_id = 本人`）。
Mapper 里 `<include refid="com.senzhi.common.mapper.BaseSql.scope"/>`。游客可看的公开数据用 `Queries.params()` 不加 scope。

## 4. 桌面端页面

页面路由 `/pages/<模块>/<页面>`，由统一骨架渲染，内容全部写在
`backend/src/main/webapp/static/js/<模块>/<页面>.js`，挂载点是 `#sz-page`。
脚本在 DOM 与公共库加载完成后执行，直接写即可。**不需要写 JSP**。

```js
(function () {
  SZ.list('#sz-page', {
    api: '/api/community/posts',
    title: '社区内容',
    typeLabel: '分享',
    columns: [
      { key: 'title', title: '标题', render: (v, row) => '<a href="' + SZ.ctx + '/pages/community/detail?id=' + row.id + '">' + SZ.esc(v) + '</a>' },
      { key: 'status', title: '状态', render: v => SZ.status(v) },
      { key: 'created_at', title: '时间', render: v => SZ.fmtTime(v) },
    ],
    filters: [{ key: 'category', label: '分类', type: 'select', options: [['NOTE','观察笔记'],['SCIENCE','科普分享']] }],
    canDelete: row => row.status === 'DRAFT' ? true : '仅草稿可删除',
    form: { fields: [{ key: 'title', label: '标题', required: true }, { key: 'content', label: '正文', type: 'textarea', cols: 12 }] },
    rowActions: [{ title: '审核', onClick: row => openReview(row) }],
  });
})();
```

`SZ`（`static/js/sz-core.js`）常用：

| 方法 | 说明 |
| --- | --- |
| `SZ.api.get(url, params)` / `SZ.api.post(url, body)` | 请求，成功返回 `data`，失败 `throw Error(message)` |
| `SZ.toast(msg, 'success'|'danger'|'warning'|'info')` | 提示 |
| `SZ.confirm(msg)` | 确认框，返回布尔 |
| `SZ.esc(v)` | HTML 转义，输出任何用户文本前必须调用 |
| `SZ.status(v)` / `SZ.badge(text, color)` | 状态标签 |
| `SZ.fmtDate(v)` / `SZ.fmtTime(v)` | 日期格式化 |
| `SZ.qs(name)` | 地址栏参数 |
| `SZ.go(path)` | 页面跳转（自动带上下文路径） |
| `SZ.upload(file, visibility, onProgress)` | 上传，返回附件 `{id,url,mediaType,...}` |
| `SZ.modal({title, body, submitText, hideSubmit, size, onSubmit})` | 通用弹窗（自定义表单/详情），`onSubmit(bodyEl)` 抛错则显示在弹窗内；返回 `{el, body, close}` |
| `SZ.me()` / `SZ.hasRole('EXPERT')` / `SZ.isAdmin()` | 当前用户 |
| `SZ.list(el, cfg)` | 统一列表组件，见 `static/js/sz-list.js` 顶部注释 |
| `SZ.map(el, opts)` | 地图组件，见 `static/js/sz-map.js` 顶部注释 |

`SZ.list` 配置要点：`columns`（`key`/`title`/`render`/`width`）、`filters`、`fixedParams`、`form.fields`
（type：text/number/date/datetime-local/textarea/select/switch/upload/point/boundary/static/hidden）、
`canDelete`、`rowActions`、`toolbar`、`detail`、`onLoaded`。组件自动提供关键词、筛选、分页、复选、
全选本页、单条删除、批量删除（失败项逐条列出）、空数据提示。

## 5. 移动端页面

uni-app（Vue 3），页面文件 `mobile/pages/<模块>/<页面>.vue`，**pages.json 已登记全部页面路径，不要再改 pages.json**。
公共能力：

| 引入 | 说明 |
| --- | --- |
| `import { get, post, upload, chooseImage, chooseAudio, download } from '../../utils/request.js'` | 请求与上传 |
| `import { getMe, hasRole, isAdmin, refreshMe } from '../../utils/auth.js'` | 当前用户与角色 |
| `import { fmtDate, statusName, confirm, showBatchResult, fmtLngLat, fmtNum } from '../../utils/format.js'` | 格式化与提示 |
| `import { fileUrl } from '../../utils/config.js'` | 文件完整地址 |
| `<sz-list :config="cfg" @detail="fn" @action="fn" @toolbar="fn" ref="list" />` | 统一列表（查询、筛选、分页、复选、批量删除、新增/编辑表单） |
| `<sz-form ref="form" :fields="fields" title=".." @submit="fn" />` | 通用表单弹层，`this.$refs.form.open(row, overrides)` |
| `<sz-map mode="view|point|rect|circle|polygon" :value :point :points :lines :current @change />` | 地图 |
| `<sz-badge :value="status" />` | 状态标签 |

`sz-list` 的 `config` 与桌面端 `SZ.list` 基本一致（`api`、`columns`、`filters`、`canDelete`、`form.fields`、`actions`、`toolbar`、`titleKey`、`badgeKey`），
接口约定相同。需要自定义页面（详情、聊天、采集等）时直接写普通 Vue 页面，列表部分尽量复用 `sz-list`。

样式：全局类在 `App.vue`（`sz-page`、`sz-card-box`、`sz-section-title`、`sz-kv`、`sz-btn-primary`、`sz-btn-outline`、`sz-tip`…）。触屏按钮高度不小于 68rpx，常用操作不能依赖悬停。

## 6. 数据与边界 JSON

- 边界：矩形 `[[lng,lat] 左下,[lng,lat] 右上]`；圆形 `{"center":[lng,lat],"radius":米}`；多边形 `[[lng,lat],...]`。
- 坐标系 WGS84，十进制度，显示 6 位小数；经度 longitude 在前。
- 位置来源：`GPS` / `MAP` / `MANUAL` / `SIMULATED`。人工补位不得标记为 GPS 实测。
- 模拟接口结果必须标注"模拟结果"，不得伪装为真实智能推理。

## 7. 自检

```bash
bash tests/javac-check.sh <模块包>        # 只编译本模块，不与他人冲突
```

- 不要运行 `mvn`、不要重启 Tomcat、不要 `git commit`（由集成人统一处理）。
- XML 的 `id` 必须与 Mapper 接口方法一一对应；`#{}` 里的属性名要与 `@Param` 对应。
- 交付前逐条核对本模块的任务书要求，并在说明里列出已实现与未实现的点。
