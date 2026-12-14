# D5　Git / GitHub 协作报告

> 团队：cs2412-team04 / TeamX　项目：CampusOverflow 校园问答与声誉平台
> 仓库：<https://github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow>
> 基线：tag `v1.0.3`（2026-11-29）；main 已合并 v1.0.4 收口 PR #299
> 提交人：陈明哲（D4/D5）　日期：2026 年 12 月

## 1. 仓库基本信息

| 项 | 内容 |
| --- | --- |
| 仓库地址 | github.com/hbuas-se-2026fall/cs2412-team04-campus-overflow |
| 最终标签 | `v1.0.3`（2026-11-29）；`v1.0.1`→`v1.0.3` 均有 tag + GitHub Release |
| main 保护 | 禁止直接推送；2 Approve；后端/前端/容器三项必需检查；`enforce_admins=true` |
| develop 保护 | 1 Approve；后端/前端必需检查；规则集 `develop required checks` |
| 总提交数（不含合并） | 366（5 人合计，2026-12-10 快照） |
| 已合并 PR / 对应 PBI | 232 / 48 条 PBI（PB-01～PB-48），另有关闭缺陷 Issue |

## 2. 分支策略与提交规范

采用 GitHub Flow：`main` 始终保持可发布；每个 Issue 一条短生命周期分支，PR 合并后删除。命名规则：

- `feature/<issue>-<英文描述>`（如 `feature/128-observability`）
- `fix/<issue>-<描述>`、`docs/<主题>`、`test/<主题>`
- 历史分支名 `feature/<拼音>-<主题>` 保留不改。

提交采用 Conventional Commits，PR 描述用 `Closes #<issue>` 关联；示例：

```text
feat(reputation): 发起悬赏并冻结积分 (#50)
fix(outbox): 失败后保持后续事件顺序 (#289)
test(answer): 补非提问者采纳的越权测试
docs(defense): 补 D4/D5 证据与统计
```

## 3. 成员贡献统计

| 成员 | 学号 | 提交数（不含合并） | 合并 PR 数 | 参与 Review 的 PR 数 | 主要负责模块 |
| --- | --- | ---: | ---: | ---: | --- |
| 青岑 | 2024121106 | 102 | 64 | 95 | Q&A 投票/评论、Bounty、Discovery、管理页 |
| 魏志国 | 2024121111 | 83 | 60 | 109 | PO、Backlog、发布/验收、账号/课程 |
| 刘俊琒 | 2024121117 | 68 | 30 | 33 | Q&A 问题侧、徽章/查询、CI |
| 陈明哲 | 2024117218 | 60 | 50 | 85 | CI/覆盖率、声誉幂等、可观测、发布 |
| 房国栋 | 2024117169 | 53 | 28 | 34 | 前端体验、通知、Grafana/部署 |

> 统计命令：`git shortlog -sne --no-merges main`；`gh pr list --state merged`；reviews 逐 PR API 汇总。代码行数受格式化/生成代码影响，只作参考。

## 4. Code Review 示例

以下评审均能在 GitHub PR 记录中复核；陈明哲作为非作者 Reviewer 参与，作者不能自批。

| PR | 作者 | 评审人 | 评审关注点 | 结果 |
| --- | --- | --- | --- | --- |
| #271 课程角色语义 | 魏志国 | 陈明哲、房国栋 | 并发改派是否导致课程无主/双 TEACHER；`ID-1014` 错误码；全量 `mvn verify`（ArchitectureTest + JaCoCo ≥0.70） | Approve；CI 绿后合并 |
| #268 前端审计 | 房国栋 | 陈明哲、魏志国 | 其他页面是否把写操作失败复用为整页加载失败；ESLint + tsc + Vitest | Approve；前端门禁绿后合并 |
| #296 发件箱顺序/死信 | 刘俊琒 | 陈明哲、青岑 | 分区严格顺序、死信隔离、k6 压测、FlowIT 断言 | 青岑 CHANGES_REQUESTED → 修复后 Approve |

评审规则：每个 PR 至少 1 名非作者 Approve；main 发布 PR 至少 2 名；评审意见 24 小时内响应；作者逐条回复后由 SM 合并。

## 5. 提交时间分布与迭代节奏

| Sprint | 时间 | 目标 | 交付/节奏 |
| --- | --- | --- | --- |
| S0 | 10-22 ~ 11-02 | 仓库/环境/CI/Backlog/DDD 就绪 | 基础设施与文档先行 |
| S1 | 11-03 ~ 11-13 | 注册→提问→列表→详情 Walking Skeleton | 主链路打通；采纳顺延 S2 |
| S2 | 11-09 ~ 11-20 | 声誉/悬赏冻结→结算/退款 | S2 提前收口，进入 S3 |
| S3 | 11-16 ~ 11-17 | 搜索/相关/通知 | 压缩执行 2 天，31 SP |
| S4 | 11-17 ~ 11-19 | 稳定化/可观测/v1.0 发布 | 发布后补 v1.0.1～v1.0.3 修复 |

提交并非期末集中：S0 先落基础设施，S1～S3 按上下文推进，S4 收口后仍有安全/质量补丁线；每日提交分布见 GitHub Insights → Contributors / Commit activity（答辩可现场打开）。

## 6. 协作问题复盘

**问题**：v1.0.3 发布时 develop 与 main 分叉，发布 PR #273 因 README / v1.0.1 Notes 冲突变为 dirty。

**处理**：从 develop 新建 `release/v1.0.3-sync`，合入 main 后按“main 已发布内容优先、保留 develop 新审计口径”解决冲突，重新开 #275，2 个 Approve + 四项检查后合并。

**预防**：发布前先 compare / merge-base；文档区分“tag 快照 / main HEAD”；发布 PR 只带发布范围。

## 7. 证据命令

```bash
git shortlog -sne --no-merges main
gh pr list --state merged --limit 500
# Review：逐 PR 调 /pulls/{n}/reviews 汇总
# 分支保护：GitHub Settings → Branches / Rulesets
```

## 8. 结论

5 名成员均有提交、PR 与非作者 Review；main/develop 均有分支保护与必需检查；232 个已合并 PR 与 48 条 PBI 可追溯；发布线 v1.0.1→v1.0.3 有 tag/Release/CI 记录。协作不是“一人包揽、其他人挂名”。

> 数字为 2026-12-10 快照；答辩时若仓库继续推进，以当时 GitHub 页面为准。

