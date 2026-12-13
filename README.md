# CampusOverflow · 校园问答与声誉平台

TeamX（cs2412-team04）《软件工程》课程项目。基于 Spring Boot + React 的校园问答社区：
提问、回答、采纳、投票、评论、悬赏、声誉与徽章、中文搜索与相关问题、通知、AI 助教自动参考回答（智谱 GLM）、举报审核与账号管理。

![CampusOverflow 首页：分段排序、我的课程、热门标签与「我要提问」](docs/screenshots/ui/home.png)

## 界面预览

| 问题详情：投票、采纳、复制代码与举报 | 中文全文搜索：悬赏标记与筛选 |
| --- | --- |
| ![问题详情](docs/screenshots/ui/question-detail.png) | ![中文全文搜索](docs/screenshots/ui/search.png) |

| 声誉档案与徽章墙 | 通知中心 |
| --- | --- |
| ![声誉档案与徽章墙](docs/screenshots/ui/reputation.png) | ![通知中心](docs/screenshots/ui/notifications.png) |

### AI 助教自动参考回答（内置智谱 GLM）

![AI 助教参考回答：异步生成、专属免责横幅与防刷护栏](docs/screenshots/ui/ai-answer.png)

## 1. 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3、Spring Security、Spring Data JPA、Flyway、Spring Session |
| 前端 | React 18、TypeScript、Vite、React Router |
| 数据 | MySQL 8.0.39（ngram 中文全文索引）、Redis 7（会话、限流、视图计数） |
| 构建 | Maven 多模块、JUnit 5、AssertJ、JaCoCo、ArchUnit、Testcontainers |
| 交付 | Docker Compose、Nginx、Prometheus、Grafana、GitHub Actions |

后端是模块化单体，按限界上下文分为 `co-identity`、`co-qa`、`co-reputation`、`co-discovery`，
每个上下文内部再分 domain / application / infrastructure / interfaces / api。领域层不依赖框架。

## 2. 五分钟跑起来（本地开发）

### 2.1 前置条件

- JDK 21
- Maven 3.9+
- Node.js 20+ / npm
- Docker Desktop（MySQL、Redis、集成测试都需要）

### 2.2 起中间件

在仓库根目录：

```bash
docker compose -f deploy/docker-compose.dev.yml up -d mysql redis
```

默认端口：MySQL `3306`、Redis `6379`。

**如果本机已装 MySQL、3306 被占用**（Windows 上常见 `MySQL80` 服务），有两种做法：

方式一，先停本机服务（验证完可以再开回来）：

```bash
# Windows（管理员 PowerShell）
net stop MySQL80
docker compose -f deploy/docker-compose.dev.yml up -d mysql redis
```

方式二，把容器端口映射到 3307，不动本机 MySQL。dev compose 的端口已支持环境变量覆盖，不需要额外的覆盖文件：

```bash
# 只改 MySQL 对外端口；Redis 同理用 REDIS_PORT
MYSQL_PORT=3307 docker compose -f deploy/docker-compose.dev.yml up -d mysql redis

# 后端连 3307（默认 3306，见 application.yml 的 ${DB_PORT:3306}）
cd backend
DB_PORT=3307 mvn -pl co-bootstrap -am spring-boot:run
```

> 早期文档让你手写 `deploy/docker-compose.local.yml` 再用 `-f` 合并，并提醒 `ports` 必须写 `!override`
> 才能覆盖。该文件在 `.gitignore` 里、仓库中并不存在，容易照抄失败（审计 P-23/P-24）；
> 现已改为 `MYSQL_PORT` / `REDIS_PORT` 环境变量，无需任何本地文件。

PowerShell 写法：

```powershell
cd backend
$env:DB_PORT = "3307"
mvn -pl co-bootstrap -am spring-boot:run
```

### 2.3 启动后端（dev + demo profile）

```bash
cd backend
mvn -pl co-bootstrap -am -DskipTests package
# demo 需要 dev 的默认值（DB 密码、字段密钥），所以两个 profile 一起启用；
# 只写 --spring.profiles.active=demo 会启动失败：
#   缺 DB_PASSWORD  -> Flyway: Access denied for user 'campus' (using password: NO)
#   缺 CO_FIELD_KEY -> FieldEncryptor 构造失败（审计 P-25 记录）
java -jar co-bootstrap/target/campus-overflow.jar --spring.profiles.active=dev,demo
```

> 若 MySQL 容器映射到 3307（见 §2.2 方式二），再加 `DB_PORT=3307`。
> 审计 P-25 记录：旧版这里只写 `--spring.profiles.active=demo`，照抄会启动失败。

也可以在 IntelliJ 里直接运行 `CampusOverflowApplication`，或用
`mvn -pl co-bootstrap spring-boot:run -Dspring-boot.run.profiles=dev,demo`
（后者要求依赖已经在本地 Maven 仓库中）。

- 后端：<http://localhost:8080>
- Swagger：<http://localhost:8080/swagger-ui.html>
- 健康检查：<http://localhost:8080/actuator/health>

`demo` profile 会由 `DemoDataSeeder` 写入演示账号、课程、问题和悬赏；重复启动会跳过已存在的数据。必须同时启用 `dev` 以加载本地数据库密码与字段密钥默认值，或显式注入 `DB_PASSWORD`/`CO_FIELD_KEY`/`CO_FIELD_MAC_KEY`。
如果只想启动空库，把 profile 换成 `dev`。

### 2.4 启动前端

```bash
cd frontend
npm install
npm run dev
```

打开终端打印的地址，通常是 <http://localhost:5173/>。

如果 `localhost:5173` 被解析到 IPv6 而连不上，改用 <http://127.0.0.1:5173/>；Vite 已把 `/api` 代理到 `http://localhost:8080`。

## 3. 演示账号

`demo` profile 下密码统一为 `Campus2026`：

| 账号 | 角色 | 昵称 |
| --- | --- | --- |
| `admin01` | 管理员 ADMIN | 系统管理员 |
| `T2001` | 教师 TEACHER | 王老师 |
| `TA3001` | 助教 TA | 李助教 |
| `2023001` | 学生 STUDENT | 小明 |
| `2023002` | 学生 STUDENT | 小红 |
| `2023003` | 学生 STUDENT | 小刚 |

管理员登录后，右上角导航会出现「管理」，进入：

```text
http://localhost:5173/admin
```

可查看待认证学生、完成认证、创建教职工账号、调整角色。非管理员看不到入口，直接访问 URL 会显示“无权限访问”。

### 3.1 自定义账号提权（不用 demo 时）

学生可以在登录页「注册」自助注册；教师/管理员没有自助入口。先用学生流程注册 `T2001` / `admin01`，
再进 MySQL 提升角色并标记为已认证：

```bash
docker exec -it co-mysql mysql -ucampus -pcampus_dev_pwd campus_overflow
```

```sql
UPDATE id_user SET role = 'TEACHER', verified = TRUE WHERE username = 'T2001';
UPDATE id_user SET role = 'ADMIN',   verified = TRUE WHERE username = 'admin01';
```

改完退出并重新登录，因为会话里缓存了 Actor。

## 4. 测试与质量门禁

### 4.1 后端

```bash
cd backend
mvn test                 # 单元测试
mvn verify               # 单元测试 + 架构检查 + 覆盖率门禁 + 集成测试（需要 Docker）
```

- 领域层覆盖率门槛：`backend/pom.xml` 中 `domain.coverage.minimum=0.70`；
- 架构约束：`mvn test -pl co-bootstrap -Dtest=ArchitectureTest`；
- 集成测试用 Testcontainers 启动 MySQL 8.0.39 与 Redis 7-alpine，必须保证 Docker 可用。

### 4.2 前端

```bash
cd frontend
npm run lint
npm run format:check
npm run typecheck
npm run test:run
npm run build
```

> Vitest + Testing Library 组件测试（`src/**/*.test.tsx`）；首次需 `npm install`。

### 4.3 CI

GitHub Actions 的 `CI` 流水线包含后端编译、全量单元测试、ArchUnit、覆盖率门禁、
集成测试（Testcontainers，硬门禁，失败即阻断），以及前端 ESLint、Prettier 格式检查、
类型检查、组件单元测试（Vitest）与构建。
目标为 `main` 的 PR / `main` push 还会构建前后端镜像；`main` push 同时推送 GHCR（sha + latest）。

## 5. Docker 一键部署

### 5.1 根目录一键验收（推荐，无需手配 `.env`）

在仓库根目录直接执行（包含 MySQL 8、Redis 7、后端 `dev,demo` 种子数据、Nginx 前端，及可选智谱 GLM 开关）：

```bash
docker compose up -d --build
```

- 前端入口：<http://localhost/>（若 80 端口被占用，改用 `WEB_PORT=8081 docker compose up -d --build`）
- 后端直连：<http://localhost:8080/> ｜ Swagger：<http://localhost:8080/swagger-ui.html> ｜ 健康检查：<http://localhost/actuator/health>
- 停止清理：`docker compose down`（连演示数据卷一并清理：`docker compose down -v`）
- 如需开启 AI 助教智谱免费模型：额外传入 `CO_AI_ENABLED=true CO_AI_API_KEY=<你的智谱Key>`。

### 5.2 `deploy/` 分类编排（开发与生产隔离）

仓库另在 `deploy/` 提供两套专用的 compose：

- **本地开发** `deploy/docker-compose.dev.yml`：带默认密码、3306/6379 端口映射与 demo 数据，只在本机用；
- **生产** `deploy/docker-compose.yml`：不带 demo、不暴露 MySQL/Redis 端口，密钥/密码必须由 `deploy/.env` 注入。

生产部署：

```bash
cp deploy/.env.example deploy/.env      # 填入 DB_PASSWORD / MYSQL_ROOT_PASSWORD / CO_FIELD_KEY / CO_FIELD_MAC_KEY / GRAFANA_PASSWORD
docker compose --env-file deploy/.env -f deploy/docker-compose.yml up -d --build
```

本地开发（含 demo 数据）：

```bash
docker compose -f deploy/docker-compose.dev.yml up -d --build
```

访问：

| 服务 | 地址（生产 compose） | 地址（本地开发 dev compose） |
| --- | --- | --- |
| 前端 | <http://localhost/> | <http://localhost/> |
| 后端 API | <http://localhost/api/>（经 Nginx 同源代理，8080 不从 host 暴露） | <http://localhost:8080/> |
| Swagger | 生产默认关闭 | <http://localhost:8080/swagger-ui.html> |
| 健康检查 | <http://localhost/actuator/health>（Nginx 只开放此 actuator 端点） | <http://localhost:8080/actuator/health> |

> 生产 compose **不映射后端 8080 到 host**：直出会绕过 Nginx 的 `client_max_body_size 2m`
> 和 actuator 端点白名单（`/actuator/prometheus`、`/actuator/info` 等敏感端点）。
> 需要在容器内诊断时用：
>
> ```bash
> docker compose --env-file deploy/.env -f deploy/docker-compose.yml exec backend \
>   wget -qO- http://localhost:8080/actuator/health
> ```
>
> 从宿主机看健康检查走 Nginx：`curl http://localhost/actuator/health`（审计 2-3c：原诊断命令缺 `--env-file`）。

> ⚠️ **公网部署风险（待 PO 裁决，审计 2-3e）**：默认场景是 **HTTP 80 + `COOKIE_SECURE=false`**，
> 会话 Cookie 与登录凭据在链路上是明文。校内网/本机演示可以接受；若要对公网开放，必须二选一：
> ① 前面加 TLS（Nginx 443 + 证书）并把 `COOKIE_SECURE=true`；
> ② 只在内网/隧道内访问，不直接暴露 80 端口。
> 该取舍属产品/运维决策，代码侧不做强制（强制 `secure=true` 会让当前 HTTP 演示环境登录后立即丢会话）。

加上监控（Prometheus + Grafana）：

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.yml --profile observability up -d --build
```

| 服务 | 地址 | 默认凭据 |
| --- | --- | --- |
| Prometheus | <http://localhost:9090/> | — |
| Grafana | <http://localhost:3000/> | `admin` / `GRAFANA_PASSWORD`（生产必须显式设置） |

常用环境变量：

```text
DB_PASSWORD          MySQL campus 用户密码（生产必填，无默认值）
MYSQL_ROOT_PASSWORD  MySQL root 密码（生产必填，无默认值）
CO_FIELD_KEY         字段加密 AES 密钥（Base64 32 字节，生产必填）
CO_FIELD_MAC_KEY     字段摘要 HMAC 密钥（Base64 32 字节，生产必填）
SPRING_PROFILES      后端 profile，生产默认 prod（禁止 demo）
COOKIE_SECURE        HTTP 部署保持 false（默认 false）；Nginx 启用 TLS、全程 https:// 后必须设为 true，否则 Secure Cookie 不回传、登录后丢会话
GRAFANA_PASSWORD     Grafana 管理员密码（生产必填）
```

停止：

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.yml down
# 连数据卷一起清掉：docker compose --env-file deploy/.env -f deploy/docker-compose.yml down -v
```

> 生产 compose 默认 `prod`，`EnvironmentGuard` 会拒绝 `prod+demo`、默认密钥与默认数据库密码启动；本地开发请用 `docker-compose.dev.yml`。

## 6. 项目结构

```text
backend/
  co-shared-kernel/        共享内核（Actor、异常、事件、分页）
  co-identity/             身份、课程、角色、管理员
  co-qa/                   问题、回答、投票、评论、标签
  co-reputation/           声誉账本、徽章、排行榜、悬赏
  co-discovery/            搜索投影、全文检索、相关问题、通知
  co-bootstrap/            启动模块、安全配置、demo 数据
frontend/                  React + Vite 前端
deploy/                    Dockerfile、Compose、Nginx、Prometheus、Grafana
docs/
  adr/                     架构决策记录
  ddd/                     上下文映射、事件风暴、统一语言
  scrum/                   Sprint 计划、评审、回顾、燃尽图
  final/                   最终答辩材料与用户手册
  qa/                      测试计划与缺陷台账
```

## 7. 文档入口

- 用户手册：[`docs/final/user-guide.md`](docs/final/user-guide.md)
- 最终答辩材料：[`docs/final/README.md`](docs/final/README.md)
- 架构决策：[`docs/adr/README.md`](docs/adr/README.md)
- DDD 设计：[`docs/ddd/`](docs/ddd/)
- Scrum 记录：[`docs/scrum/`](docs/scrum/)
- 测试计划与缺陷：[`docs/qa/`](docs/qa/)
- 发布记录：[`docs/release/`](docs/release/)、[`docs/reports/`](docs/reports/)

## 8. 常见问题

| 现象 | 处理 |
| --- | --- |
| `localhost:5173` 拒绝连接 | 确认 `npm run dev` 的终端还开着；改用终端打印的地址，或 `http://127.0.0.1:5173/` |
| 登录 403 / CSRF 校验失败 | 刷新页面重新取 `XSRF-TOKEN`；不要手工构造 Cookie |
| Windows 上 `format:check` 报 `Delete ␍`（约 33 个未改动文件） | 工作区是历史 CRLF 检出：按 [`docs/dev/line-endings.md`](docs/dev/line-endings.md) 做一次重新检出（`git checkout-index -a -f`） |
| 搜索单字返回 422 `DIS-1001` | 中文 ngram 最小长度为 2，改用两个及以上字符 |
| 中文搜索无结果 | 必须使用 compose 里的 MySQL（`ngram_token_size=2`），并等待 outbox 投影完成 |
| 声誉或通知没变化 | 走事务性发件箱异步投递，检查 `outbox_event.last_error` |
| `mvn verify` 失败 | 确认 Docker 可用；Testcontainers 需要拉取 MySQL/Redis 镜像 |
| demo 启动报 `UnsupportedOperationException` | 使用最新 `develop`；S3 收口后业务代码已实现 |
| 管理员入口看不到 | 当前账号必须是 `ADMIN`；学生账号不会显示「管理」，直接访问 `/admin` 会显示无权限 |
