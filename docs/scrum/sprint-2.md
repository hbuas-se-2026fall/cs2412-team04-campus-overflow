# Sprint 2 · 执行记录（Reputation / 悬赏）

> Scrum Master：青岑（C）　PO：魏志国
> 时间盒：2026-11-09（周一）～ 2026-11-20（周五），共 10 个工作日
> 范围：PB-20～PB-30（Reputation / 悬赏）
> 范围来源：[`docs/backlog/product-backlog.md`](../backlog/product-backlog.md)
> 燃尽图：[`sprint-2-burndown.png`](sprint-2-burndown.png)（数据截至 2026-11-16 S2 收口）

---

## 一、Sprint 2 计划会（2026-11-09）

| 议题 | 结论 | 落地物 |
| --- | --- | --- |
| Sprint 目标 | 打通 Reputation / 悬赏链路：发起悬赏 → 冻结积分 → 采纳结算 / 到期退款 | 本文件 |
| 迭代范围 | PB-20～PB-30；P0 优先 PB-20、PB-21、PB-22、PB-24、PB-25、PB-27、PB-30 | `docs/backlog/product-backlog.md` |
| C 组主责 | T2-03 Bounty 聚合、T2-07 BountyService | 角色卡 C |
| 分工 | A 刘俊琒：ReputationAccount / BadgePolicy；B 魏志国：ReputationRulebook / BadgeService / 账本；C 青岑：Bounty；E 陈明哲：CI / 对账；D 房国栋：前端 / 环境 | 角色卡 |
| 本次不做 | 超出 PB-20～PB-30 的需求；Q&A 核心功能继续由 S1 交付 | — |

## 二、每日站会记录

> 三问：昨天完成什么 / 今天做什么 / 有什么阻塞。时间为站会当日 10:00，时长 ≤15 分钟。

### 2026-11-10（周二）

| 成员 | 昨日完成 | 今日计划 | 阻塞 |
| --- | --- | --- | --- |
| 魏志国 | 确认 PB-20～PB-30 验收口径 | Reputation 规则与账本联调 | 无 |
| 陈明哲 | S2 门禁与 CI 检查 | 修复 CI 配置，核对必需检查 | GitHub Actions 额度报错 |
| 刘俊琒 | ReputationAccount / BadgePolicy 实现 | 合并 reputation-core，补测试 | 无 |
| 青岑 | Bounty 聚合与 BountyService 实现，领域 3/3、服务 7/7 通过（S2 当时快照；当前领域 20、服务 28） | 提交 Bounty PR #92 | CI 被根目录 `ci.yaml` 阻塞 |
| 房国栋 | 悬赏对话框接口字段梳理 | 等待后端 DTO 后联调 | 字段未最终确定 |

**站会后动作**：青岑提交 PR #92；刘俊琒的 Reputation 核心经 PR #91 合入 develop；陈明哲确认 CI 失败根因是 develop 基线的 `.github/workflows/ci.yaml` 在根目录执行 `mvn clean test`。

### 2026-11-12（周四）

| 成员 | 昨日完成 | 今日计划 | 阻塞 |
| --- | --- | --- | --- |
| 魏志国 | Reputation 规则验收 | 核对悬赏结算与冻结积分 | 无 |
| 陈明哲 | 删除重复 CI 配置，仓库改为 Public | 重跑 develop CI | 无 |
| 刘俊琒 | Reputation 事件处理器与账本 | 补充跨模块联调测试 | 无 |
| 青岑 | PR #92、#94 已合并；整理 E3 环境证据 | 更新 env-matrix 并提交 PR #98 | 无 |
| 房国栋 | 前端课程页与悬赏入口 | 联调悬赏接口 | 无 |

**站会后动作**：仓库改为 Public，GitHub Actions 额度问题解除；青岑把环境截图归档到 `docs/lab1-submission/env/`，提交 E3 后续 PR #98。

### 2026-11-14（周六）

| 成员 | 昨日完成 | 今日计划 | 阻塞 |
| --- | --- | --- | --- |
| 魏志国 | 核对 Bounty 验收清单 | 补端到端验收 | 无 |
| 陈明哲 | 确认 Public 后 CI 可启动 | 观察 develop CI #50 | 无 |
| 刘俊琒 | Reputation 核心联调 | 补充边界测试 | 无 |
| 青岑 | PR #98 合并，E3 环境证据进入 develop | 收尾 Sprint 2 文档与 Bounty 验收 | 无 |
| 房国栋 | 前端悬赏入口联调 | 补前端构建验证 | 无 |

**站会后动作**：PR #98 合并（`edbf5c8`），develop CI #50 全部成功：后端构建与验证、前端构建、容器镜像构建均通过。

### 2026-11-15（S2 收尾补测）

| 事项 | 结果 |
| --- | --- |
| Bounty 边界测试 | points 9/10/500/501、days 0/1/14/15 已覆盖 |
| 到期与结算顺序 | 新增 `settledBountyIsNotReturnedByExpireDue`、`expiredBountyCannotBeSettledAgain` |
| 悬赏脚本 | 新增 `http/bounty.http`（学生发问题 → 教师 50 分 / 7 天 → 查 950/50） |
| 悬赏执行证据 | `scripts/bounty-smoke.ps1` 实测：教师 1000/0 → 950/50，悬赏 OPEN / 50 分，日志见 `docs/scrum/sprint-2-bounty.log`；2026-11-27 用重置脚本重跑，日志 [`docs/qa/logs/bounty-smoke-2026-11-27.log`](../qa/logs/bounty-smoke-2026-11-27.log)，声誉页截图 [`s2-bounty-950-50.png`](s2-bounty-950-50.png)（可用 950 / 冻结 50） |
| 测试结果 | S2 当时快照：`co-reputation-domain` 20 条、`co-reputation-application` 23 条通过；当前 a823251 为 20 / 72 条 |

### 2026-11-16（悬赏 950/50 演示）

demo profile 启动后，先执行 [`scripts/demo/reset-demo-account.sql`](../../scripts/demo/reset-demo-account.sql) 把 T2001 重置为 1000/0（关闭遗留 OPEN 悬赏），再执行 `scripts/bounty-smoke.ps1`：

```text
POST /api/v1/questions                    -> 201  {"id":5}
POST /api/v1/questions/5/bounty           -> 201  {"id":2}
Teacher before: available=1000, frozen=0
Bounty: status=OPEN, points=50
Teacher after : available=950, frozen=50
=== All checks passed ===
```

完整日志：[`sprint-2-bounty.log`](sprint-2-bounty.log)。

2026-11-27 复跑（当前 `DemoDataSeeder` 8 账号 / 4 问题）同样得到 1000/0 → 950/50，日志 [`docs/qa/logs/bounty-smoke-2026-11-27.log`](../qa/logs/bounty-smoke-2026-11-27.log)，教师声誉页截图 [`s2-bounty-950-50.png`](s2-bounty-950-50.png)。复跑后已再次执行重置脚本，当前 demo 库为 1000/0。

### 2026-11-16（悬赏结算与到期退款）

结算链路（教师发起悬赏 → 学生回答 → 提问者采纳）：

```text
answerer reputation before: 35
answerer reputation after : 100   (+65 = 采纳 +15 + 悬赏 +50)
teacher before: available=1000, frozen=0
teacher after : available=950,  frozen=0
bounty        : status=AWARDED, points=50
=== All checks passed ===
```

到期退款（把 `expires_at` 改成过去；此处是当时为验收临时设置 `co.reputation.bounty-expiry-interval-ms=2000` 的扫描节奏，当前默认 5 分钟，见 `application.yml`）：

```text
到期前：available=950,  frozen=50, bounty=OPEN
到期后：available=1000, frozen=0,  bounty=EXPIRED
```

日志：[`sprint-2-bounty-settle.log`](sprint-2-bounty-settle.log)、[`sprint-2-bounty-expiry.log`](sprint-2-bounty-expiry.log)。

## 三、燃尽图与数据

口径：纵轴为 Sprint 2 迭代范围内尚未完成的 Story Point；完成指代码合入 `develop` 且对应验收通过。S2 范围 PB-20～PB-30 合计 42 SP。D5 未逐日记录，表中 0 仅表示 `v0.3.0` 收口，不是实测燃尽值；D2 也未逐日记录，沿用 D1 的实际剩余。

| 日期 | 工作日 | 理想剩余 | 实际剩余 | 当日完成 |
| --- | --- | --- | --- | --- |
| 2026-11-09 | D0 | 42 | 42 | 计划会，未开工 |
| 2026-11-10 | D1 | 38 | 32 | PB-24 / PB-25（Bounty，各 5 SP，共 10 SP）随 PR #92 合入 |
| 2026-11-12 | D2 | 34 | 32 | Reputation 核心与 E3 环境证据合入；未逐日记录，按持平处理 |
| 2026-11-14 | D3 | 30 | 29 | PR #98 合并，CI #50 全绿 |
| 2026-11-15 | D4 | 26 | 24 | 悬赏边界/顺序测试、`http/bounty.http`、S2 收尾补测 |
| 2026-11-16 | D5 | 22 | 未逐日实测（收口记为 0） | `v0.3.0` 发布，S2 收口；D5 未逐日记录，0 表示"迭代结束"而非"当日实测燃尽到 0"；燃尽图仅为收口示意，不是实测曲线（审计 W-13） |

燃尽图：

![Sprint 2 burndown](sprint-2-burndown.png)

生成脚本：[`scripts/dev-env/make-sprint2-burndown.ps1`](../../scripts/dev-env/make-sprint2-burndown.ps1)。

## 四、看板状态

- Done：
  - T2-03 Bounty 聚合（PR #92）
  - T2-07 BountyService（PR #92）
  - Bounty 边界与到期/结算顺序测试（PR #110）
  - 悬赏 950/50 与结算/退款演示（PR #111、#112）
  - Reputation 查询授权（PR #109）
  - E3 环境证据（PR #98，属 Lab 1 交付）
  - 悬赏对话框与个人声誉主页（PR #100）
  - Sprint 2 燃尽图与回顾/彩排记录
- In Progress：无
- In Review：无
- To Do（S3 起）：
  - SearchQuery / RelatedQuestionPolicy / DiscoveryQueryService
  - 通知、搜索与相关推荐

## 五、风险与对策

| 风险 | 影响 | 对策 | 状态 |
| --- | --- | --- | --- |
| GitHub Actions 额度/账单 | CI job 无法启动，PR 卡住 | 仓库改为 Public，Actions 免费；对失败 run 重新运行 | 已解除 |
| 根目录 `ci.yaml` 重复且路径错误 | 所有 PR 的 Java CI 10 秒必红 | 删除 `ci.yaml`，只保留 `ci.yml` | 已解除 |
| Reputation 依赖未合入 | BountyService 无法端到端联调 | 先做领域层与服务层 fake 测试，依赖合入后补联调 | 已解除 |
| 评审等待 | PR 无法及时合并 | 指定非作者评审，24 小时内响应 | 已解除 |

## 六、验收

- [x] Bounty 领域测试 3/3 通过
- [x] Bounty 服务测试 7/7 通过
- [x] PR #92 合并进 `develop`
- [x] PR #94 / #98（环境证据）合并进 `develop`
- [x] develop CI #50 通过（后端、前端、容器镜像）
- [x] 悬赏边界：points 9/10/500/501、days 0/1/14/15、重复 open、自答退款
- [x] 到期与结算顺序单元测试（先结算不再到期、先到期不再结算）
- [x] `http/bounty.http` 已加入（demo 账号，脚本可一键跑）
- [x] 教师 50 分 / 7 天悬赏：可用 950、冻结 50（`sprint-2-bounty.log`）
- [x] 结算端到端：回答者声誉 35 → 100（采纳 +15 + 悬赏 +50），发起人冻结归零（`sprint-2-bounty-settle.log`）
- [x] 到期退款端到端：950/50 → 1000/0，悬赏 EXPIRED（`sprint-2-bounty-expiry.log`）
- [x] Sprint 2 燃尽图归档（`sprint-2-burndown.png`）

- [x] demo profile 启动并能加载演示数据（证据：[docs/reports/t2-14-demo-profile.md](../reports/t2-14-demo-profile.md)）
- [x] T2-14 DemoDataSeeder 数据落库核对（6 账号 / 1 课程 / 3 问题）

## 七、关联链接

- Bounty PR：[#92](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/92)
- 环境证据 PR：[#94](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/94)、[#98](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/98)
- 合并提交：`edbf5c8`（PR #98）
- 团队仓库：<https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow>
- Bounty 测试与脚本：[#110](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/110)
- Bounty 950/50 证据：[#111](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/111)
- 结算/到期退款证据：[#112](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/112)
- Reputation 查询授权：[#109](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/109)
- 前端悬赏对话框与声誉页：[#100](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/pull/100)

## 八、Sprint 2 回顾与改进项

### 做得好的

- Bounty 从聚合、服务到 HTTP 脚本、950/50、结算、到期退款形成了可重复的端到端证据（前置重置脚本 `scripts/demo/reset-demo-account.sql`，2026-11-27 已复跑）；
- 并发/重复提交和事件幂等被测试锁住，而不是只靠口头约定；
- 仓库改为 Public 后 CI 恢复，外部依赖（ReputationAccount、事件处理器）合入后 Bounty 链路顺利联调；
- 前端 #100 补齐悬赏对话框、个人声誉页，后端接口字段一次对齐。

### 遇到的问题

| 问题 | 影响 | 改进 |
| --- | --- | --- |
| GitHub Actions 额度与重复 `ci.yaml` | PR 长期红灯 | 仓库改 Public；只保留 `ci.yml` |
| ReputationAccount 未合入时 Bounty 无法端到端 | 只能先用 fake 测试 | 先锁依赖顺序，再做跨模块联调 |
| demo 种子自带一笔 OPEN 悬赏 | 950/50 演示前需重置账户 | 把重置 SQL 写进脚本前置说明 |
| IntelliJ Community 不能运行 `.http` | 投票/悬赏脚本无法直接执行 | 增加 PowerShell 等价脚本，日志作为证据 |
| PowerShell 5.1 对无 BOM 中文脚本不友好 | 脚本解析失败 | 证据脚本使用 ASCII 请求体，日志固定为英文摘要 |

### 下一 Sprint 改进

1. 跨上下文依赖先确认合并顺序，再开始跨模块验收；
2. demo 数据每次演示前执行固定的重置/种子脚本；
3. 所有验收证据同时保留脚本、日志和截图三类，避免只有口头结论；
4. 代码 PR 与 SM 文档 PR 分开，减少合并冲突。

## 九、Sprint 2 评审彩排记录

日期：2026-11-16　主持人：青岑　范围：S2 六条验收

| # | 验收点 | 彩排结果 | 证据 |
| --- | --- | --- | --- |
| 1 | 教师初始 1000、学生 0 | ✅ | `ReputationRulebookTest`、demo 账户 |
| 2 | 采纳 +15、徽章、自答不变 | ✅ | `ReputationSettlementTest`、`ReputationEventHandlersTest` |
| 3 | 赞 +10 / 踩 −2 / 改投 −12 / 每日 200 上限 | ✅ | `ReputationRulebookTest` |
| 4 | 50 分 / 7 天悬赏、结算、到期退款 | ✅ | `sprint-2-bounty*.log`、`bounty-smoke.ps1` |
| 5 | 排行榜、流水 403、对账 | ✅ | `ReputationQueryAuthorizationTest`、`ReputationApiImplTest`、#100 |
| 6 | 全量测试与发布标签 | ✅ 测试通过；`v0.3.0` 已发布（tag `a4114dc`） | CI、测试流水、[`release-v0.2.0-v0.3.0.md`](../reports/release-v0.2.0-v0.3.0.md) |

彩排结论：第 1～5 条可在评审时按顺序演示；第 6 条 `v0.3.0` 已于 2026-11-16 发布（tag `a4114dc`，PR #115）。

## 十、Sprint Review 状态（2026-11-25 审计补记）

> 本节按 S1 的补记口径写，不补造会议、不追认发言。

**结论：S2 未召开独立的正式 Sprint Review。** §九是面向演示的“评审彩排”，不是 Sprint Review：
没有 PO/干系人参加的正式验收会议记录，也没有 Review 决议与待办。S2 的验收由 §九彩排 + 各测试用例覆盖，
PO 最终验收合并到 2026-11-25 的 v1.0 范围复核。

**S2 结论：功能通过、流程未完成。** 正式 Review/Retro 未执行，PO 验收为补记；下列缺口不因功能通过而消失。

**缺口与改进**：S2 与 S1 时间重叠（S2 11-09 开始，S1 11-13 才结束），导致 S2 启动时 S1 的“采纳”仍未收口；
后续 Sprint 应在计划会明确依赖的前置 Sprint 收口条件，并把 Review 排进时间盒，而不是用彩排替代。

> **【2026-11-29 审计 W-29/W-30 补记】**
> 1. **时间盒口径**：v0.3.0 于 11-16 提前发布（S1/S2 重叠挤压、功能已过验收场景），11-17～11-20 仅剩收尾未逐日记录，属提前收口而非时间盒内完整执行（W-30）。
> 2. **9.1 七维度 PO 验收表（代拟，结论待 PO 本人签认）**：①可运行软件 ✅（悬赏 950/50、采纳 +15、对账 []，见 §九彩排与 QA 日志）；②提交历史 ✅（署名规范，PR #100/#102/#114）；③贡献者 ✅（identity-audit 5/5）；④PR 与评审 ✅（非作者 Approve）；⑤Issue ✅（#44~#58 挂接）；⑥分支 ✅（保护生效）；⑦CI/Scrum 工件 ⚠️（正式 Review/Retro 未开，见 §十）。**签认栏：魏志国 ______ 日期 ______**
