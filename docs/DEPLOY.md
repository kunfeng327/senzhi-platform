# 森知平台 部署与运行说明

本项目是「森知野生动植物识别与知识服务平台」的课程设计实现，包含三部分：

| 部分 | 目录 | 说明 |
| --- | --- | --- |
| 后端 + 桌面端 | `backend/` | SSM（Spring 5.3 + Spring MVC + MyBatis，XML 配置，非 Spring Boot），JSP + JSTL 页面，打包为 `senzhi.war` |
| 移动端 | `mobile/` | uni-app（Vue 3，HBuilderX 工程），与桌面端共用同一后端接口 |
| 数据库脚本 | `sql/` | `01_schema.sql` 建库建表，`02_init_data.sql` 初始化数据 |

## 1. 环境要求

| 软件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | 17 及以上 | 编译与运行 |
| Maven | 3.8 及以上 | 打包后端 |
| Apache Tomcat | 9.x | Servlet 4.0（`javax.servlet`），不要用 Tomcat 10+ |
| MySQL | 8.x 及以上 | 字符集 `utf8mb4` |
| Node.js | 18 及以上 | 仅在需要本地编译移动端 H5 时使用 |
| HBuilderX | 3.8 及以上 | 运行 / 打包移动端（`mobile/` 直接作为 HBuilderX 工程打开） |

## 2. 初始化数据库

1. 用 root 登录 MySQL 后执行建表脚本（脚本会删除并重建 `senzhi` 库）：

   ```bash
   mysql -uroot -p --default-character-set=utf8mb4 < sql/01_schema.sql
   mysql -uroot -p --default-character-set=utf8mb4 < sql/02_init_data.sql
   ```

2. 所有数据库账号口令统一为 `123456`（课程演示约定）。应用通过环境变量读取连接信息，未设置时使用默认值：

   | 环境变量 | 默认值 | 说明 |
   | --- | --- | --- |
   | `SENZHI_DB_URL` | `jdbc:mysql://localhost:3306/senzhi?...` | JDBC 地址 |
   | `SENZHI_DB_USER` | `root` | 数据库账号 |
   | `SENZHI_DB_PASSWORD` | `123456` | 数据库口令 |
   | `SENZHI_UPLOAD_DIR` | `${java.io.tmpdir}/senzhi-uploads` | 上传文件保存目录 |

   也可以在后端的工作目录放一个 `jdbc-local.properties`（不入库），或用 `-Dsenzhi.config=/path/jdbc-local.properties` 指定。

3. 复制初始化样本文件：把 `tests/media/seed/` 下的文件复制到上传目录的 `seed/` 子目录
   （例如 `$SENZHI_UPLOAD_DIR/seed/`）。初始化数据中的物种图片、样本都指向这里。
   `deploy/redeploy.sh` 会自动完成这一步。

## 3. 打包与部署后端

```bash
cd backend
mvn clean package -DskipTests
```

生成的 `backend/target/senzhi.war` 复制到 Tomcat 的 `webapps/` 下，启动 Tomcat，访问：

- 桌面端首页：<http://localhost:8080/senzhi/>
- 健康检查：<http://localhost:8080/senzhi/api/health>

Windows 下建议把 Tomcat 与上传目录放在**不含中文的路径**中，否则 JVM 参数与文件路径容易乱码。

### 本项目自带的辅助脚本

```bash
bash deploy/dev-restart.sh     # 重新打包并部署到独立的测试 Tomcat（端口 8090），启动后轮询健康检查
bash deploy/redeploy.sh --run  # 只打包、部署并在前台运行
```

脚本默认使用 `CATALINA_HOME` 指向的 Tomcat，并以 `SENZHI_TOMCAT_BASE`（默认 `deploy/tomcat`）作为独立的
CATALINA_BASE，不与本机已有的 Tomcat 相互影响；测试库地址默认 `127.0.0.1:3307`，可用 `SENZHI_DB_URL` 覆盖。

## 4. 运行移动端

1. 打开 HBuilderX，选择「文件 → 导入 → 从本地目录导入」，选择 `mobile/` 目录。
2. 「运行 → 运行到浏览器」。开发服务器（端口 8081）会把 `/senzhi` 代理到 `http://127.0.0.1:8090/senzhi`
   （见 `mobile/manifest.json` 的 `h5.devServer.proxy`），后端地址不同时修改这里。
3. 打包为 H5：「发行 → 网站-PC Web 或手机 H5」，把产物放到后端 war 的 `m/` 目录即可同源访问。
4. 运行为 App 或小程序时没有代理，需要在 `mobile/utils/config.js` 中把 `BASE_URL` 改成后端的局域网地址。

## 5. 演示账号

口令均为 `123456`，密保问题「最喜欢的季节是哪个？」答案「秋天」。

| 账号 | 角色 | 登录后默认首页 |
| --- | --- | --- |
| `admin` | 超级管理员 | 数据概览 |
| `manager` | 系统管理员 | 账号与权限 |
| `chenbai` | 单位管理者（示范保护单位） | 作业区 |
| `liuqing` | 单位管理者（第二家单位） | 作业区 |
| `baiyang`、`kesong` | 作业人员（示范保护单位） | 个人空间 |
| `zhuqing` | 作业人员（第二家单位） | 个人空间 |
| `sumulan`、`wendjuan`、`luxun` | 专家 | 专家工作台 |
| `zhoul`、`wutai`、`zhenglu` | 注册用户 | 个人空间 |

游客无需登录即可浏览：平台首页、物种图鉴、样本库、社区已发布内容、已公开的专家问答。

## 6. 自检

```bash
bash tests/javac-check.sh <模块包>   # 只编译指定模块及其依赖的公共包
bash tests/js_check.sh               # 桌面端页面脚本语法检查
bash tests/vue_check.sh              # 移动端页面脚本语法检查
PYTHONIOENCODING=utf-8 python tests/smoke_test.py   # 接口冒烟测试（需要后端已启动）
```

`tests/smoke_test.py` 默认访问 `http://127.0.0.1:8090/senzhi`，可把地址作为第一个参数传入。
