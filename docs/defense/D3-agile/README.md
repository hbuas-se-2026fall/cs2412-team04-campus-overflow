# D3 · 敏捷过程证据包（CampusOverflow / TeamX）

> 提交路径：`docs/defense/D3-agile/`　｜　团队仓库：<https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow>
> 编制目的：证明本项目是**按 Sprint 逐步迭代**完成，而非期末突击。所有日期、Issue / PR 编号、commit 均来自团队仓库真实记录，可按文末 §5 的命令复核。

## 0. 一页看懂：迭代总览

| Sprint | 计划窗口（实际） | Sprint Goal | 范围 / 交付 | 版本标签 | 记录 |
| --- | --- | --- | --- | --- | --- |
| S0 启动 | 10-22 ～ 11-02 | 仓库、环境、CI、Backlog、团队就绪 | 13 SP 全交付 | `v0.1.0`（补打） | [sprint-0.md](sprint-0.md) |
| S1 问答核心 | 11-03 ～ 11-13 | 提问→回答→投票→评论主链路 | 40 SP 范围 / 交付 28 SP（70%） | `v0.2.0` | [sprint-1.md](sprint-1.md) |
| S2 声誉激励 | 11-09 ～ 11-20（11-16 提前收口） | 声誉/徽章/悬赏/排行榜 | 42 SP 范围 / 主体交付 | `v0.3.0` | [sprint-2.md](sprint-2.md) |
| S3 内容发现 | 计划 11-23～12-04，实际 11-16～11-17 | 搜索、相关问题、通知；移除骨架 | 31 SP 全交付 | `v0.9.0`(RC) → 并入 v1.0.0 | [sprint-3.md](sprint-3.md) |
| S4 稳定发布 | 计划 12-07～12-11，实际 11-17～11-19 | 稳定化、可观测、发布与答辩 | 发布项交付 | `v1.0.0` → `v1.0.3` | [sprint-4.md](sprint-4.md) |

**提交分布（反驳"最后两天突击"的核心证据）**——仓库 584 次提交（含 merge）分布在 **8 个连续工作周**：

| 周 | 2026-W43 | W44 | W45 | W46 | W47 | W48 | W49 | W50 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 提交数 | 6 | 117 | 79 | 29 | 230 | 50 | 33 | 40 |

从 10 月下旬（W43）到 12 月中旬（W50）每周都有提交，代码是随 Sprint 持续演进的，不是答辩前临时生成。复核：`git log --all --format='%ad' --date=format:'%Y-W%V' | sort | uniq -c`。

## 1. 文件清单（对应模板 C）

| 模板要求 | 本证据包文件 | 说明 |
| --- | --- | --- |
| （一）产品待办列表 C1 | [product-backlog.md](product-backlog.md) | 48 条 PBI（PB-01～48），MoSCoW 优先级、故事点、Sprint 归属、Issue 映射、验收依据 |
| （二）Sprint 记录 C2 | [sprint-0.md](sprint-0.md) ～ [sprint-4.md](sprint-4.md) | 每份含：基本信息表、计划会、计划/认领待办、燃尽图、评审与回顾、出勤 |
| （二）燃尽图 | [burndown/](burndown/) | S1/S2/S3 真实燃尽图 PNG；S0 启动周、S4 发布周以发布检查/任务表替代（如实标注） |
| （三）站会记录 C3 | [standup-log.md](standup-log.md) | 各 Sprint 站会/同步记录（三问格式），日期可查证 |
| 真实性说明与复核 | [verification.md](verification.md) | 证据口径、已知过程缺口（如实声明）、老师核验命令 |

## 2. 角色与分工（全程可查证）

PO：**魏志国**（wgz / 2123345397-star）　｜　SM：**陈明哲**（cmz666-BOT）、**刘俊琒**（Liujunfeng520，S0/S1）
Dev/QA：**青岑**（qing963666）、**房国栋**（fangguodong / 2177023844）
> 来源：`docs/team/role-commitment.md`、`docs/team.md`（5 人签署于 2026-10-26）。A/B/C/D/E 为角色卡代号：
> A 刘俊琒（问题聚合与命令/查询）· B 魏志国（回答、投票、采纳）· C 青岑（发现、通知、悬赏）· D 房国栋（前端/环境）· E 陈明哲（骨架、CI、质量）。

## 3. 关键里程碑（PR / tag 真实编号）

| 日期 | 事件 | 证据 |
| --- | --- | --- |
| 10-22 | 仓库初始化，首个 commit `620a67c` | `git log --reverse` |
| 11-05 | S1 主链路合入 `develop`（PR #86，2 名非作者 Approve） | sprint-1.md §二 |
| 11-16 | S2 悬赏 950/50、结算/退款端到端通过；`v0.3.0`（`a4114dc`） | sprint-2.md §二/§九 |
| 11-16~17 | S3 搜索/相关/通知合入（PR #117～#133），`mvn verify` 27 模块全绿 | sprint-3.md §二/§六 |
| 11-17 | `v1.0.0` 发布（PR #135，main `10925c7`） | sprint-4.md §三 |
| 11-29 | 最终 `v1.0.3` 发布（main `e2c0849`），审计修复收口 | sprint-4.md §三 |
| 12-06 | 两次答辩彩排完成（14:55 / 14:30，每人 ≥2 分钟） | `docs/final/rehearsal-log.md` |

## 4. 关于"过程真实性"的声明

本证据包**不粉饰、不虚构**：团队真实记录显示 S1/S2 未召开独立正式 Review、S3/S4 站会未按每周≥3 次逐日留痕、S4 未单独生成燃尽图。这些缺口在各 Sprint 记录与 [verification.md](verification.md) 中**如实标注并说明替代证据**（可运行增量、CI 记录、PR 合并节奏、彩排记录）。答辩口径是"用每个 Sprint 的真实可运行增量 + Scrum 工件 + CI 记录证明过程真实"，而不是靠补造会议纪要。这也是课程《评分标准》所鼓励的"以证据说话"。

## 5. 老师核验命令（一键复核）

```bash
cd cs2412-team04-campus-overflow
# 1) 提交按周分布（非突击）
git log --all --format='%ad' --date=format:'%Y-W%V' | sort | uniq -c
# 2) 各版本标签指向的 commit
git tag --sort=creatordate
# 3) 48 条 PBI 的 Issue 状态分布（44 完成 / 3 不做 / 1 Won't）
curl -s "https://api.github.com/repos/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues?state=all&per_page=100" \
 | python -c "import sys,json,collections; d=[i for i in json.load(sys.stdin) if 'pull_request' not in i and 27<=i['number']<=74]; print(len(d), collections.Counter((i['state'],i['state_reason']) for i in d))"
```

> 更细的逐 Sprint 证据、Issue/PR 对照与已知缺口说明见 [verification.md](verification.md)。
