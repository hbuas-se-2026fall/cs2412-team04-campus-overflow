# 读路径基线与缓存命中（PB-45 / #71）

本目录存放 `scripts/perf/run-baseline.ps1` 自动生成的压测报告：`baseline-<yyyyMMdd-HHmm>.md`。

脚本与阈值说明见 [`scripts/perf/README.md`](../../scripts/perf/README.md)。

## 已知基线状态

| 项 | 状态 |
|---|---|
| 脚本就绪 | ✅ `scripts/perf/questions-read.js`（k6）+ `run-baseline.ps1`（采集 + 报告） |
| 实机基线数据 | ⬜ 待在有 `dev,demo` 数据栈的机器上执行 `pwsh scripts/perf/run-baseline.ps1` 后补入 |
| 缓存命中率 | ⬜ 同上，报告生成时自动填入（Redis keyspace 前后差值） |

> 没有真实数据之前不放占位数字：压测结论必须来自可复现的运行记录，
> 拍脑袋的 p95 会污染后续回归对比。第一份报告生成后，把文件名与关键分位数补进上表。

## 复现

```powershell
docker compose -f deploy/docker-compose.dev.yml up -d
pwsh scripts/perf/run-baseline.ps1 -Vus 20 -Duration 2m
```

## 报告口径

- 延迟：k6 `Trend` 自定义指标（`qa_list_duration` / `qa_search_duration` / `qa_detail_duration`），单位 ms；
- 命中率：Redis `INFO stats` 的 `keyspace_hits` / `keyspace_misses` 增量之比（压测前清 `qa:list:*`）；
- 失败率：`http_req_failed`、`qa_read_ok`；
- 详情路径统一带 `countView=false`，压测不写浏览量，避免把 `RedisViewCounter` 的异步回写打爆；
- 登录先 `GET /api/v1/auth/csrf` 取 `XSRF-TOKEN`（用 **Cookie 原始值**，响应体的掩码 token 无效），
  再带 `X-XSRF-TOKEN` 头 `POST /api/v1/auth/login`；登录失败脚本 `fail()` 硬失败
  （不会用匿名会话把基线跑成"假绿"）。
