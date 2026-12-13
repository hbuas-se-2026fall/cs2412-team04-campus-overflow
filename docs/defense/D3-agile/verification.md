# D3 证据真实性与核验指南

> 本文件说明证据包的来源口径、可核验路径，以及**如实声明的过程缺口**。答辩时老师若追问"这是不是补造的"，用本文件 + 仓库真实记录回答。

## 1. 证据来源（全部来自团队仓库，非事后杜撰）

| 证据类别 | 真实来源 | 核验方式 |
| --- | --- | --- |
| Sprint 时间盒与 Goal | `docs/scrum/sprint-0.md`～`sprint-4.md`、`docs/final/04-process.md` §4.1 | 仓库文件 + git log 提交日期 |
| 48 条 PBI / 故事点 / Issue 映射 | `docs/backlog/product-backlog.md`、`planning-poker.md` | GitHub Issues #27～#74 |
| 验收标准（Gherkin） | `docs/backlog/stories/*.feature`（13 条独立/复用场景） | 仓库文件 |
| 站会记录 | `docs/scrum/sprint-0/1/2.md` §二、`sprint-3.md` §四、`docs/team/daily-standup-01.md` | 仓库文件 + commit 时间 |
| 燃尽图 | `docs/scrum/sprint-1/2/3-burndown.png`（含生成脚本 `scripts/dev-env/make-sprint*-burndown.ps1`） | 图片 + 脚本数据 |
| PR / 合并 / Approve | GitHub PR #78/#86/#89/#91/#92/#98/#117/#120/#126/#132/#135 等 | GitHub API 或网页 |
| 版本标签 | `v0.1.0`/`v0.2.0`/`v0.3.0`/`v0.9.0`/`v1.0.0`/`v1.0.3` | `git tag` + `git show` |
| 提交分布 | 584 次提交，跨 W43～W50 共 8 周 | `git log` 统计 |

## 2. "非期末突击"的三条硬证据

1. **提交跨 8 个连续周**：W43(6)、W44(117)、W45(79)、W46(29)、W47(230)、W48(50)、W49(33)、W50(40)。从 10-22 初始化到 12 月中旬持续演进。
   ```bash
   git log --all --format='%ad' --date=format:'%Y-W%V' | sort | uniq -c
   ```
2. **每个 Sprint 都有可运行增量 + 版本标签**：v0.1.0(10月) → v0.2.0(11-05 主链路) → v0.3.0(11-16 悬赏) → v0.9.0(11-17) → v1.0.0(11-17) → v1.0.3(11-29)，标签指向的 commit 可用 `git show <tag>` 核验日期。
3. **每个关键功能都有当日闭环的 PR 证据**：如 S1 的 CI 红灯 11-05 当日由 PR #89 修复并合入，站会记录与 PR 合并时间吻合，说明是随迭代即时处理，而非期末补写。

## 3. 已知过程缺口（如实声明，不粉饰）

团队原始记录明确标注了以下未按模板 100% 执行的 Scrum 事件。本证据包**不补造会议纪要或燃尽图**，而是给出替代证据：

| Sprint | 缺口 | 替代证据 | 声明出处 |
| --- | --- | --- | --- |
| S0 | 未生成燃尽图；站会未每周≥3 次 | Lab1 清单、环境矩阵、3 次站会记录 | sprint-0.md §七 |
| S1 | 未召开正式 Review / 回顾；站会 2 次 | 28/40 SP 交付、PR #86/#89、PO 验收补记（条件通过） | sprint-1.md §七/§八 |
| S2 | 未召开独立正式 Review（用彩排替代） | 6 条验收彩排全通过、v0.3.0 发布、悬赏端到端日志 | sprint-2.md §十 |
| S3 | 无单独计划会纪要；仅 2 次同步；站会非逐日 | 按当日合并 PR 归集的执行表、PO 验收、燃尽图 | sprint-3.md §四 |
| S4 | 计划会/站会/Review/Retro 未执行；无燃尽图 | 发布检查清单、任务表、两次彩排、v1.0.3 | sprint-4.md §6.2 |

> 课程《评分标准》鼓励"以证据说话、如实记录"。以上缺口在原文档中已登记为过程改进项（见 `docs/final/04-process.md` §4.4），答辩时主动说明比被问出更可信。

## 4. 老师核验命令（可直接运行）

```bash
cd cs2412-team04-campus-overflow

# A. 提交按周分布（非突击）
git log --all --format='%ad' --date=format:'%Y-W%V' | sort | uniq -c

# B. 版本标签与指向 commit 的日期
for t in $(git tag --sort=creatordate); do echo -n "$t "; git log -1 --format='%ad %h' --date=short "$t"; done

# C. Sprint 关键 PR 的合并时间（示例：S1 主链路、发布 PR）
gh pr view 86 --json mergedAt,title,reviews
gh pr view 135 --json mergedAt,title,reviews

# D. 48 条 PBI 的 Issue 状态（44 完成 / 3 不做 / 1 Won't）
curl -s "https://api.github.com/repos/hbuas-se-2026fall/cs2412-team04-campus-overflow/issues?state=all&per_page=100" \
 | python -c "import sys,json,collections; d=[i for i in json.load(sys.stdin) if 'pull_request' not in i and 27<=i['number']<=74]; print(len(d), collections.Counter((i['state'],i['state_reason']) for i in d))"

# E. 团队仓库
# https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow
```

## 5. 答辩口径建议（30 秒讲清）

> "我们的敏捷过程不是靠补文档，而是每个 Sprint 都有可运行增量和版本标签：10 月底 v0.1.0 跑通环境，11-05 v0.2.0 打通提问到投票，11-16 v0.3.0 完成悬赏结算，11-17 v1.0.0 发布，11-29 v1.0.3 收口。584 次提交分布在 8 个连续周。站会、燃尽图、PR 合并时间都能在仓库里对上。有几处 Scrum 事件因课程时间压缩没做全，我们在过程记录里如实标注了，并用交付增量和 CI 记录作为替代证据。"
