# 读路径压测脚本（PB-45 / #71）

问题「列表 / 搜索 / 详情」三条读路径的 k6 压测脚本与缓存命中基线采集器。

- `questions-read.js` —— k6 脚本，三个 constant-vus 场景并行：列表（命中 Redis 列表缓存）、搜索（MySQL ngram）、详情（QS-01 考核对象）；
- `run-baseline.ps1` —— 一键跑基线：健康检查 → 清 `qa:list:*` 缓存 → 采 Redis keyspace 前后快照 → 跑 k6 → 输出 `docs/perf/baseline-<时间戳>.md`。

## 前置条件

1. 开发栈已启动：`docker compose -f deploy/docker-compose.dev.yml up -d`（带 `dev,demo` profile，有 DemoDataSeeder 数据）；
2. 本机有 Docker（k6 以 `grafana/k6` 容器运行，不需要本地装 k6）；
3. 后端可访问：`http://localhost:8080/actuator/health/readiness` 返回 `UP`。

## 登录要走 CSRF（脚本已内置）

后端安全链对 `POST /api/v1/auth/login` 做 CSRF 双提交校验，**不带 `X-XSRF-TOKEN` 一律 403
（`AUTH-403-CSRF`）**。`questions-read.js` 的 `setup()` 因此是两步：

1. `GET /api/v1/auth/csrf` → 下发 `XSRF-TOKEN` Cookie；
2. 把 **Cookie 里的原始值**放进 `X-XSRF-TOKEN` 头再 `POST /api/v1/auth/login`
   （k6 的 VU Cookie Jar 会自动带上第 1 步的 Cookie）。

> ⚠️ 别用响应体里的 `{ token }`：那一个是 XOR **掩码后**的展示值，实测放进请求头仍然 403。
> 前端 `frontend/src/api.ts` 也是读 Cookie。
>
> 本机对 `dev` profile 实测（2026-12-06）：
> `无头 → 403 AUTH-403-CSRF`、`掩码 body token → 403 AUTH-403-CSRF`、`Cookie 原始值 → 过校验`。

登录失败时脚本走 `fail()` **硬失败**，而不是只记一条 check：读接口匿名也返回 200，
如果登录挂了还继续跑，基线会带着匿名会话"跑绿"，QS-01 的 p95 就是假的。
所以看到 `登录失败 HTTP 403` 时先修登录（多半是 CSRF 或账号），不要怀疑阈值。

## 跑一次基线

```powershell
# 默认 20 VU × 2 分钟
pwsh scripts/perf/run-baseline.ps1

# 高压基线
pwsh scripts/perf/run-baseline.ps1 -Vus 50 -Duration 5m

# 端口被占用时（例如宿主机 80/8080 冲突，后端映射到 8081）
pwsh scripts/perf/run-baseline.ps1 -BaseUrl http://localhost:8081
```

只跑 k6、不采 Redis 指标（本机没起 `co-redis-dev` 时用）：

```powershell
pwsh scripts/perf/run-baseline.ps1 -SkipK6   # 只做健康检查与缓存清理
```

## 阈值（写进 k6 thresholds，未达标时 k6 退出码 99）

| 指标 | 阈值 | 依据 |
|---|---|---|
| `http_req_failed` | `< 1%` | 读路径不应有 5xx |
| `qa_read_ok` | `> 99%` | 三个场景的 200 比例 |
| `qa_list_duration` p95 | `< 200ms` | 列表走 Redis cache-aside |
| `qa_search_duration` p95 | `< 400ms` | 无缓存，MySQL 全文检索 |
| `qa_detail_duration` p95 | `< 300ms` | QS-01 |

阈值是**下限门槛**，不是目标值；基线报告记录真实分位数，回归时对比同一台机器的报告。

## 缓存命中基线怎么读

`run-baseline.ps1` 在压测前只清 `qa:list:*`（列表缓存 + 代际键 `qa:list:gen`），不动浏览计数、
不动登录限流键，所以对演示数据是非破坏性的。

- 压测前 `keyspace_hits/misses` 与压测后各取一次，差值算出**命中率**；
- 冷启动后前 N 次请求必然 miss（回源 DB 并回填），所以命中率是「稳态命中率」，与并发数、时长相关；
- 命中率明显偏低（例如 < 50%）通常意味着：写操作在频繁推进 `qa:list:gen`（每次发问/编辑都会让整代列表失效），
  或 Redis `allkeys-lru` 把代际键驱逐了。**先看缺陷记录里的 Q-56（缓存交错）与 Q-42（Lua 合并）是否复发。**

指标侧可以在 Grafana 对照 `http_server_requests_seconds{uri="/api/v1/questions/{questionId}"}` 的 p95，
与本文档的报告同口径。

## 产物

- `docs/perf/baseline-<yyyyMMdd-HHmm>.md` —— 每次运行自动生成，含延迟分位数 + 命中率 + 复现命令；
- 报告需要提交到仓库时，保留与 release tag 对应的那一份即可，其余留在本地。
