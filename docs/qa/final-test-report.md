# v1.0 最终测试报告（青岑本地复核）

> 日期：2026-11-29
> 基线：发布对照为 main 的 `v1.0.1`（tag `08613ec`，2026-11-28）；本报告的实际验证树为 `origin/develop` `a823251` + 本轮审计修复（含新增 Testcontainers IT 与前端组件测试）。tag 与本地审计树是两套口径，不能互相替代。
> 环境：Windows 11 / JDK 21.0.10 / Maven 3.9.2；前端 Node.js
> 说明：本报告只记录本轮实际跑过的命令；Testcontainers 集成测试已在 Docker Desktop 29.9.3 上跑通。
> 复跑记录：2026-11-29 执行 `mvn -B -f backend/pom.xml test -Djacoco.skip=true -DskipITs`，结果 BUILD SUCCESS、**282 单测**；在同一基线重跑前端 Vitest 21 条全绿。测试日志 [`logs/mvn-test-2026-11-29.log`](logs/mvn-test-2026-11-29.log) / provenance [`mvn-test-2026-11-29.md`](logs/mvn-test-2026-11-29.md)。含 Testcontainers 的完整 verify 日志为 282+7： [`logs/mvn-verify-7it-2026-11-29.log`](logs/mvn-verify-7it-2026-11-29.log)；覆盖率另用 `-DskipITs` 在 `a823251` 重跑，四个 domain 的 `check-domain-coverage` 通过，日志 [`logs/mvn-verify-coverage-2026-11-29.log`](logs/mvn-verify-coverage-2026-11-29.log)。

## 一、后端单元测试

```bash
cd backend
export JAVA_HOME="E:/java内容/jaavaa/jdk-21.0.10"
export PATH="$JAVA_HOME/bin:/e/java内容/IntelliJ IDEA Community Edition 2023.2.2/plugins/maven/lib/maven3/bin:$PATH"
mvn -o test -Djacoco.skip=true -DskipITs
```

结果：**BUILD SUCCESS，282 个测试，0 失败 / 0 错误**。

| 模块 | 测试数 |
| --- | ---: |
| `co-shared-kernel` | 3 |
| `co-identity-domain` | 13 |
| `co-identity-application` | 12 |
| `co-identity-infrastructure` | 1 |
| `co-qa-domain` | 44 |
| `co-qa-api` | 8 |
| `co-qa-application` | 56 |
| `co-qa-infrastructure` | 6 |
| `co-reputation-domain` | 20 |
| `co-reputation-application` | 73 |
| `co-reputation-infrastructure` | 3 |
| `co-discovery-domain` | 6 |
| `co-discovery-application` | 29 |
| `co-bootstrap` | 8（ArchUnit 1 + EnvironmentGuard 7） |

> 另有 `CampusOverflowFlowIT` 7 条集成测试由 failsafe 执行，已于 2026-11-29 在 Docker Desktop 29.9.3 + Testcontainers 上跑通；
> 完整口径为 **282 单测 + 7 集成 = 289**。

## 二、前端

```bash
cd frontend
npm run typecheck
npm run test:run
npm run build
```

结果：**typecheck 通过，Vitest 21 条通过（errors 8 + BountyDialog 6 + AdminUsersPage 5 + NotificationsPage 2），Vite build 通过**。

## 三、未覆盖项与已知限制

- `CampusOverflowFlowIT`（Testcontainers MySQL 8 + Redis 7，7 条）已在本地 2026-11-29 跑通；其中新增用例校验 P5 `rep_vote_award`/通知索引随 Flyway 落库，并在真实 MySQL 上并发投两票验证 score=2、qa_vote=2。
- JaCoCo 覆盖率已在 `a823251` 用 `mvn verify -DskipITs -Djacoco.skip=false -Djacoco.dataFile=E:/tmp/coverage-109b.exec` 重采；四个 domain 的 `report` 与 `check-domain-coverage` 均执行并通过。根 POM 已统一 agent/report/check 的 exec 路径；详见 [`final/screenshots/coverage/README.md`](../final/screenshots/coverage/README.md) 与 [`logs/mvn-verify-coverage-2026-11-29.md`](logs/mvn-verify-coverage-2026-11-29.md)。
- **Q-53～Q-71**：19 项（VoteAward 实际入账、READ_COMMITTED、悬赏锁、搜索投影防御等）已在本轮修复，但 Q-53/54/57/59 等仍需真实 MySQL 交错 IT；Q-63 已于 2026-11-27 在本地真实 MySQL 核对（非零账户缺 marker 0 条）。Q-64（排行榜 rebuild 窗口）、Q-65（浏览量故障注入）、Q-66（回答/评论删除通知）、Q-67（角色提升积分，待 PO）、Q-68（对账缺口）、Q-69/70（多实例）、Q-71（Outbox 跨模块）仍是已知限制/未验证项。完整状态见 [`defects.md`](defects.md) 末尾。
- 前端现有 21 条测试（错误码 8 + 悬赏 6 + 管理页 5 + 通知 2），已覆盖通知未读数/单条已读/全部已读与管理页关键操作；通知分页、搜索页筛选/排序、权限细节渲染仍缺自动化测试。
- 同用户并发投票与“删除顶层评论/并发回复不留孤儿”已由 FlowIT 覆盖；Outbox 乱序、缓存代际、多实例时钟等场景仍需真实 MySQL/Redis 集成测试或故障注入验证。

> **本地复跑留证（2026-11-29，W-104/W-105 补）**：在 main `93163a1`（PR #259 合并后，含 #256/#257 全部修复）本机全量 `mvn test` **BUILD SUCCESS**（JDK 25，`-Djacoco.skip=true -Dnet.bytebuddy.experimental=true` 本机兼容参数；正式口径仍以 CI Linux run [`46213510675`](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/actions/runs/46213510675) 与合并后 develop 最新 run 为准）。

## 四、2026-12-05 v1.1 并发与故障注入补充

本轮按 Issue #282–#287 新增 6 条真实 MySQL/Redis IT，同时修复 `CampusOverflowFlowIT` 中 JDBC 轮询在 CI 上偶发的 `EmptyResultDataAccessException`：

- Q-33 #282：悬赏发起人账户缺失，`REQUIRES_NEW` 子事务失败，采纳 +15 仍提交；
- Q-35 #283：投票与回答删除交错，不给已删除回答计分；
- Q-42 #284：失败 FLUSHING 批次合并只落库一次，已应用批次不回灌；
- Q-45 #285：不同标签顺序并发创建不死锁，标签计数一致；
- Q-56 #286：旧代际列表结果不能写入失效后的新代际缓存；
- Q-59 #287：悬赏结算与采纳 +15 各只记一次流水。

执行：

```bash
mvn -B -pl co-bootstrap -am verify -Dtest=none \
  -Dsurefire.failIfNoSpecifiedTests=false \
  -Dit.test=CampusOverflowFlowIT -Dfailsafe.failIfNoSpecifiedTests=false
```

结果：**Tests run: 17, Failures: 0, Errors: 0, Skipped: 0**（原 11 条 + 本轮 6 条）。

Q-33/Q-35/Q-42/Q-45/Q-56/Q-59 已从 `defects.md` §3.3 移入 §3.1；Q-68（对账完整性）与 Q-71（Outbox 跨模块顺序）仍保留为 v1.1，Q-64/Q-65 按 PO v1.0.3 决策接受风险。