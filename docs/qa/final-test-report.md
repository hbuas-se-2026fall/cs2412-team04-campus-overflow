# v1.0 最终测试报告（青岑本地复核）

> 日期：2026-11-27
> 基线：`origin/develop` `a823251`（PR #254～#257 合并后；`AdminUserServiceTest` 8 条与 `AdminUsersPage.test.tsx` 2 条已包含在该树）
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

> 另有 `CampusOverflowFlowIT` 6 条集成测试由 failsafe 执行，已于 2026-11-27 在 Docker Desktop 29.9.3 + Testcontainers 上跑通；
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

- `CampusOverflowFlowIT`（Testcontainers MySQL 8 + Redis 7，6 条）已在本地 2026-11-27 跑通；其中新增用例校验 P5 `rep_vote_award`/通知索引随 Flyway 落库，并在真实 MySQL 上并发投两票验证 score=2、qa_vote=2。
- JaCoCo 覆盖率已在 `a823251` 用 `mvn verify -DskipITs -Djacoco.skip=false -Djacoco.dataFile=E:/tmp/coverage-109b.exec` 重采；四个 domain 的 `report` 与 `check-domain-coverage` 均执行并通过。根 POM 已统一 agent/report/check 的 exec 路径；详见 [`final/screenshots/coverage/README.md`](../final/screenshots/coverage/README.md) 与 [`logs/mvn-verify-coverage-2026-11-29.md`](logs/mvn-verify-coverage-2026-11-29.md)。
- **Q-53～Q-71**：19 项（VoteAward 实际入账、READ_COMMITTED、悬赏锁、搜索投影防御等）已在本轮修复，但 Q-53/54/57/59 等仍需真实 MySQL 交错 IT；Q-63 已于 2026-11-27 在本地真实 MySQL 核对（非零账户缺 marker 0 条）。Q-64（排行榜 rebuild 窗口）、Q-65（浏览量故障注入）、Q-66（回答/评论删除通知）、Q-67（角色提升积分，待 PO）、Q-68（对账缺口）、Q-69/70（多实例）、Q-71（Outbox 跨模块）仍是已知限制/未验证项。完整状态见 [`defects.md`](defects.md) 末尾。
- 前端现有 21 条测试（错误码 8 + 悬赏 6 + 管理页 5 + 通知 2），通知分页/未读数、权限渲染等关键路径仍缺自动化测试。
- 投票并发、Outbox 乱序、缓存代际等并发场景仍需要真实 MySQL/Redis 集成测试或故障注入验证。
