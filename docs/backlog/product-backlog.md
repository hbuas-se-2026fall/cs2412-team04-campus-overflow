# Product Backlog 产品待办列表

> **W-117 注（2026-11-29）**：Lab1 初版 Backlog 为 51 条（含「选课审批 P0 / S1-03 个人资料 / 市场」等后未映射项）；重排收敛为 48 条（PB-01~PB-48），PB-48（选课审批）Won't、PB-41/43/45 Could 延后——初版条目去向以此为准，非「PO 未做」。
项目：CampusOverflow 校园问答平台
范围：V3 完整 Product Backlog（48 条，Sprint 0 ~ Sprint 4）

> 依赖关系（V3 §5.5）：见 [`dependency-map.md`](dependency-map.md)——含 Mermaid 总览图、关键前置关系表与可并行簇。
> 估点口径：[`planning-poker.md`](planning-poker.md)；看板同步：[`board-sync-2026-11-17.md`](board-sync-2026-11-17.md)。

| ID | 用户故事 | 史诗 | 优先级 | SP | 归属迭代 | Issue |
| --- | --- | --- | --- | --- | --- | --- |
| PB-01 | 搭建团队私有仓库与分支保护 | E0 | Must | 3 | S0 | [#27](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/27) |
| PB-02 | 本地环境一键启动与冒烟 | E0 | Must | 2 | S0 | [#28](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/28) |
| PB-03 | DDD 事件风暴与统一语言 | E0 | Must | 3 | S0 | [#29](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/29) |
| PB-04 | 渐进式 CI 质量门禁 | E0 | Must | 2 | S0 | [#30](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/30) |
| PB-05 | 注册、登录与加入课程 | E1 | Must | 3 | S0 | [#31](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/31) |
| PB-06 | 发布带标签与课程的问题 | E2 | Must | 5 | S1 | [#32](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/32) |
| PB-07 | 分页浏览问题列表 | E2 | Must | 3 | S1 | [#33](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/33) |
| PB-08 | 查看问题详情 | E2 | Must | 2 | S1 | [#34](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/34) |
| PB-09 | 回答未删除的问题 | E2 | Must | 3 | S1 | [#35](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/35) |
| PB-10 | 采纳最佳答案 | E2 | Must | 5 | S1 | [#36](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/36) |
| PB-11 | 问题/回答投票、改投与撤销 | E2 | Must | 5 | S1 | [#37](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/37) |
| PB-12 | 编辑问题与回答 | E2 | Must | 3 | S1 | [#38](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/38) |
| PB-13 | 软删除问题与回答 | E2 | Must | 3 | S1 | [#39](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/39) |
| PB-14 | 教师认证优质回答 | E2 | Should | 2 | S1 | [#40](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/40) |
| PB-15 | 评论与一层回复 | E2 | Must | 3 | S1 | [#41](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/41) |
| PB-16 | 热门标签浏览 | E2 | Should | 1 | S1 | [#42](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/42) |
| PB-17 | QaQueryApi 查询问题引用 | E2 | Must | 1 | S1 | [#43](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/43) |
| PB-18 | 行走骨架与空监听器 | E0 | Must | 1 | S1 | [#44](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/44) |
| PB-19 | 前端编辑/删除/评论与错误提示 | E7 | Should | 3 | S1 | [#45](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/45) |
| PB-20 | 开立声誉账户 | E3 | Must | 3 | S2 | [#46](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/46) |
| PB-21 | 采纳 +15 声誉记账 | E3 | Must | 5 | S2 | [#47](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/47) |
| PB-22 | 投票声誉与每日上限 | E3 | Must | 5 | S2 | [#48](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/48) |
| PB-23 | 里程碑徽章 | E3 | Should | 3 | S2 | [#49](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/49) |
| PB-24 | 发起悬赏与冻结积分 | E4 | Must | 5 | S2 | [#50](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/50) |
| PB-25 | 悬赏结算与到期退款 | E4 | Must | 5 | S2 | [#51](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/51) |
| PB-26 | 周/月/学期/总排行榜 | E3 | Should | 5 | S2 | [#52](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/52) |
| PB-27 | 声誉档案与流水 | E3 | Must | 3 | S2 | [#53](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/53) |
| PB-28 | 每日对账结果查看 | E3 | Should | 2 | S2 | [#54](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/54) |
| PB-29 | 悬赏对话框与个人声誉主页 | E7 | Should | 3 | S2 | [#55](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/55) |
| PB-30 | Reputation 应用层单元测试 | E6 | Must | 3 | S2 | [#56](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/56) |
| PB-31 | 中英文搜索与筛选排序 | E5 | Must | 5 | S3 | [#57](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/57) |
| PB-32 | 搜索投影幂等更新 | E5 | Must | 5 | S3 | [#58](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/58) |
| PB-33 | 相关问题推荐 | E5 | Should | 3 | S3 | [#59](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/59) |
| PB-34 | 站内通知（回答/采纳/认证/悬赏/徽章） | E5 | Must | 5 | S3 | [#60](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/60) |
| PB-35 | @提及提醒 | E5 | Should | 3 | S3 | [#61](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/61) |
| PB-36 | 通知列表与已读 | E5 | Must | 3 | S3 | [#62](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/62) |
| PB-37 | 端到端测试与覆盖率 | E6 | Must | 3 | S3 | [#63](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/63) |
| PB-38 | demo profile 演示数据 | E6 | Should | 1 | S3 | [#64](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/64) |
| PB-39 | Discovery 应用层单元测试 | E6 | Must | 3 | S3 | [#65](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/65) |
| PB-40 | 禁用违规账号并下线 | E1 | Should | 5 | S4 | [#66](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/66) |
| PB-41 | 个人资料查看与修改 | E1 | Could | 3 | S4（v1.0.4 增量补齐） | [#67](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/67) |
| PB-42 | 前端体验优化 | E7 | Should | 3 | S4 | [#68](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/68) |
| PB-43 | 通知红点 SSE 实时刷新 | E7 | Could | 5 | S4（未做，见决策记录） | [#69](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/69) |
| PB-44 | Grafana 运维指标 | E6 | Should | 2 | S4 | [#70](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/70) |
| PB-45 | 问题列表压测与缓存 | E6 | Could | 3 | S4（未做，见决策记录） | [#71](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/71) |
| PB-46 | docker compose 一键部署 v1.0 | E6 | Must | 2 | S4 | [#72](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/72) |
| PB-47 | 管理员管理页面 | E1 | Could | 3 | S4 | [#73](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/73) |
| PB-48 | 教师审批选课申请 | E1 | Won't | 8 | - | [#74](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/74) |

## 迭代点数合计

| 迭代 | Backlog 条目 | SP 合计 |
| --- | --- | --- |
| Sprint0 | PB-01 ~ PB-05 | 13 |
| Sprint1 | PB-06 ~ PB-19 | 40 |
| Sprint2 | PB-20 ~ PB-30 | 42 |
| Sprint3 | PB-31 ~ PB-39 | 31 |
| Sprint4 | PB-40 ~ PB-47 | 26 |
| 未排期 | PB-48（Won't） | 8 |
| **合计** | 48 条 | **160** |

### S4 范围内未交付项（决策留痕）

v1.0.0 于 2026-11-17 发布并冻结范围，以下三条 Could 项**未交付**，从 S4 迭代移出（26 SP → 实际交付 15 SP。**W-33 注**：15 SP 为 S4 迭代口径；v1.0.0 tag 内不含 PB-42——其 PR #151 合入 15:50 晚于 tag 11:01，属 tag 后增量）：

| PBI | 用户故事 | SP | Issue | 处置 |
| --- | --- | ---: | --- | --- |
| PB-41 | 个人资料查看与修改 | 3 | [#67](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/67) | v1.0.0 时移出；2026-12-05 已于后续增量补齐学院/班级修改（`PATCH /api/v1/users/me`） |
| PB-43 | 通知红点 SSE 实时刷新 | 5 | [#69](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/69) | 维持页面拉取 + 手动刷新，移入 v1.1 |
| PB-45 | 问题列表压测与缓存 | 3 | [#71](https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues/71) | Redis 缓存已交付；压测转 tech-debt |

理由、替代能力与后续见 [`docs/reports/s4-deferred-items-decision.md`](../reports/s4-deferred-items-decision.md)（T4-06 决策记录）；
Issue 侧的关闭/标签同步（44 done / 3 不做 / 1 Won't）见 [`board-sync-2026-11-17.md`](board-sync-2026-11-17.md)。

## 团队 Sprint 1 承诺（P0）

团队当前 Sprint 1 承诺 P0 = **US-01 ~ US-04 = 13 SP**：
PB-05（注册，3）+ PB-06（发布问题，5）+ PB-07（列表，3）+ PB-08（详情，2）。
该承诺是 V3 全量 Backlog 的子集，与 Sprint 0 的 13 SP（PB-01~05）不是同一口径；
承诺明细见 `docs/sprint/sprint-1-plan.md`。

> 点数说明：PB-08 采用团队 Sprint 0 复估的 **2 点**（指导书参考值为 5 点），因此 Sprint1 合计为
> **40 点**，不是指导书表格里的 43 点。其余条目沿用指导书参考值。
> 估点记录见 [`planning-poker.md`](planning-poker.md)。

## 与验收标准文件的对应

`.feature` 文件按故事命名，与本文档编号对应如下：

| Backlog | 说明 | 验收标准 |
| --- | --- | --- |
| PB-05 | 注册、登录、加入课程 | `US-01.feature` |
| PB-06 | 发布问题 | `US-02.feature` |
| PB-07 | 问题列表 | `US-03.feature` |
| PB-08 | 问题详情 | `US-04.feature` |
| PB-09 | 提交回答 | `US-09-answer-question.feature` |
| PB-10 | 采纳答案 | `US-08-accept-answer.feature` |
| PB-11 | 投票 | `US-05-upvote-answer.feature`（仅回答投票 3 场景；问题投票/改投/撤销由 `AnswerAndVoteServiceTest`、集成测试覆盖——W-48 口径注） |
| PB-12 | 编辑问题与回答（Must） | `US-12-edit-content.feature` |
| PB-13 | 软删除问题与回答（Must） | `US-13-soft-delete.feature` |
| PB-14 | 教师认证优质回答（Should） | 复用 `US-09-answer-question.feature` 的回答链路 + 领域用例 `AnswerTest.Endorsing`（认证仅管理者、未认证过、已删拒绝） |
| PB-15 | 评论与一层回复 | `US-15-comment.feature` |
| PB-16 | 热门标签浏览（Should） | `TagController.popular`（limit 1–50）由集成测试覆盖；`US-07-tag-filter.feature` 实为标签筛选场景、未含热门标签（W-49 口径注） |
| PB-17 | QaQueryApi 查询问题引用（Must） | 技术接口：`QaQueryApiImplTest` 4 条 + 悬赏/通知 E2E（`BountyAndAccountTest`、通知用例），无用户场景 |

### 其余 PBI 的验收依据（用户故事之外的条目）

48 条 PBI 中只有上表 13 条有独立/复用的 `.feature` 场景；其余条目（含 16 条 Must）
以**领域/应用层测试、接口测试或可复核报告**作为验收依据，不虚构 Gherkin 文件。对照如下：

| Backlog | 验收依据（真实存在） |
| --- | --- |
| PB-01 / PB-02 / PB-04 | `docs/lab1-submission/README.md`（仓库与分支保护）、`docs/final/03-quality.md`（CI 门禁）、`docs/reports/s4-clean-env-full-flow.md` |
| PB-03 | `docs/ddd/events.md`、`docs/ddd/context-map.md`、`docs/ddd/glossary.md` |
| PB-18 | `docs/adr/009-渐进式质量门禁.md`、`ArchitectureTest`、行走骨架空监听器（tech-debt #44） |
| PB-20 / PB-21 / PB-22 / PB-27 | `ReputationAccount`、`ReputationEventHandlersTest`、`ReputationRulebookTest`、`ReputationQueryAuthorizationTest` |
| PB-24 / PB-25 | `QingcenBountyServiceTest`、`BountyAndAccountTest`、`http/bounty.http` |
| PB-30 / PB-39 | `docs/final/03-quality.md` 各模块用例数与覆盖率报告 |
| PB-31 / PB-32 | `DiscoveryQueryServiceTest`、`SearchIndexProjectorTest`、`docs/scrum/sprint-3-search.md` |
| PB-34 / PB-36 | `NotificationProjectorTest`、`NotificationServiceTest`、`http/discovery.http` |
| PB-37 | `CampusOverflowFlowIT`、`docs/final/03-quality.md` 覆盖率 |
| PB-40 | `docs/reports/s4-disable-account.md`（禁用账号 + 会话撤销） |
| PB-46 | `docs/reports/s4-compose-fullstack-verify.md`、`docs/reports/s4-clean-env-full-flow.md` |

> 审计 W-03/W-07/W-47 更正：此前"Must 项已全部有验收依据"的表述过度——上表 13 条为 `.feature` 依据，
> 本表覆盖其余条目（含 16 条 Must）的测试/报告依据。两条表合起来覆盖全部 48 条，
> 但**有验收依据 ≠ 有 Gherkin 场景**：用户可见故事中有 16 条 Must 无独立 feature， pb 编号见上表，
> 评审按"测试/报告可复核"认定，不宣称全部有 Gherkin。孤儿文件 `US-06-favorite-question.feature`
> 无对应 PBI（收藏未纳入 v1.0.0，见 `docs/scrum/sprint-1-demo.md`），不计入映射。
