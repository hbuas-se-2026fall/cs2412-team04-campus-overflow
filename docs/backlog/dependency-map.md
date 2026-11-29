# PBI 依赖关系图（V3 §5.5）

> 审计 W-04 收口（2026-11-25，PO 魏志国）：全仓库此前没有「依赖图 / 前置 PBI」产物，本节补齐。
> 画法：以**交付顺序**（Sprint 主轴）为主干，箭头表示「前者必须先于后者存在」。同一 Sprint 内的强依赖单独标注。
> 主数据源：[`product-backlog.md`](product-backlog.md)（48 条 PBI 的优先级/点数/归属迭代）。

---

## 1. 总览（Sprint 主干 + 上下文依赖）

```mermaid
graph TD
  subgraph S0["Sprint 0 · 启动与基础设施"]
    PB01[PB-01 仓库与分支保护]
    PB02[PB-02 本地一键启动]
    PB03[PB-03 DDD 事件风暴]
    PB04[PB-04 渐进式 CI]
    PB05[PB-05 注册/登录/加入课程]
  end

  subgraph S1["Sprint 1 · Q&A 核心"]
    PB06[PB-06 发布问题]
    PB07[PB-07 问题列表]
    PB08[PB-08 问题详情]
    PB09[PB-09 提交回答]
    PB10[PB-10 采纳答案]
    PB11[PB-11 投票]
    PB12[PB-12 编辑内容]
    PB13[PB-13 软删除]
    PB14[PB-14 教师认证回答]
    PB15[PB-15 评论]
    PB16[PB-16 热门标签]
    PB17[PB-17 QaQueryApi]
    PB18[PB-18 行走骨架]
    PB19[PB-19 前端编辑/删除/评论]
  end

  subgraph S2["Sprint 2 · 声誉与激励"]
    PB20[PB-20 声誉账户]
    PB21[PB-21 采纳 +15]
    PB22[PB-22 投票声誉/日上限]
    PB23[PB-23 里程碑徽章]
    PB24[PB-24 发起悬赏/冻结]
    PB25[PB-25 悬赏结算/退款]
    PB26[PB-26 排行榜]
    PB27[PB-27 声誉档案/流水]
    PB28[PB-28 每日对账]
    PB29[PB-29 悬赏对话框/声誉页]
    PB30[PB-30 Reputation 单测]
  end

  subgraph S3["Sprint 3 · 内容发现"]
    PB31[PB-31 搜索与筛选]
    PB32[PB-32 搜索投影幂等]
    PB33[PB-33 相关问题]
    PB34[PB-34 站内通知]
    PB35[PB-35 @提及]
    PB36[PB-36 通知列表/已读]
    PB37[PB-37 E2E 与覆盖率]
    PB38[PB-38 demo 数据]
    PB39[PB-39 Discovery 单测]
  end

  subgraph S4["Sprint 4 · 稳定化与发布"]
    PB40[PB-40 禁用账号]
    PB42[PB-42 前端体验]
    PB44[PB-44 Grafana 指标]
    PB46[PB-46 compose 一键部署]
    PB47[PB-47 管理页]
    PB41[PB-41 个人资料 · Could 未交付]
    PB43[PB-43 通知 SSE · Could 未交付]
    PB45[PB-45 列表压测 · Could 未交付]
    PB48[PB-48 选课审批 · Won't 未纳入]（W-137 补 2026-11-29）
  end

  %% Sprint 主干
  S0 --> S1 --> S2 --> S3 --> S4

  %% S1 内部依赖
  PB05 --> PB06 --> PB07 --> PB08
  PB06 --> PB09 --> PB10
  PB08 --> PB11
  PB08 --> PB15
  PB06 --> PB12
  PB06 --> PB13
  PB09 --> PB14
  PB06 --> PB16
  PB08 --> PB17
  PB09 --> PB19
  PB08 --> PB19

  %% S2 依赖（跨上下文）
  PB17 --> PB21
  PB17 --> PB24
  PB10 --> PB21
  PB11 --> PB22
  PB20 --> PB21
  PB20 --> PB22
  PB20 --> PB24
  PB24 --> PB25
  PB21 --> PB23
  PB20 --> PB26
  PB20 --> PB27
  PB20 --> PB28
  PB22 --> PB30
  PB25 --> PB30

  %% S3 依赖（事件驱动）
  PB06 --> PB32
  PB09 --> PB32
  PB13 --> PB32
  PB10 --> PB32
  PB08 --> PB31
  PB31 --> PB33
  PB09 --> PB34
  PB10 --> PB34
  PB14 --> PB34
  PB25 --> PB34
  PB23 --> PB34
  PB15 --> PB35
  PB34 --> PB36
  PB35 --> PB36
  PB31 --> PB37
  PB36 --> PB37

  %% S4 依赖
  PB42 --> PB46
  PB44 --> PB46
  PB47 --> PB46
  PB40 --> PB46
```

## 2. 关键前置关系（文字版，供评审逐条核对）

| PBI | 前置（必须先完成） | 原因 |
| --- | --- | --- |
| PB-06 发布问题 | PB-05 | 需要已登录用户与课程归属 |
| PB-08 详情 / PB-07 列表 | PB-06 | 读模型来自发布事件投影 |
| PB-09 提交回答 → PB-10 采纳 | PB-09 → PB-10 | 采纳需要已存在的回答 |
| PB-11 投票 / PB-15 评论 / PB-14 教师认证 | PB-08 / PB-09 | 目标对象必须先存在 |
| **PB-17 QaQueryApi** | PB-08 | Reputation/Discovery 跨上下文问「问题是否开放、作者是谁」的唯一入口 |
| PB-20 声誉账户 | PB-05 | 注册事件触发开户 |
| **PB-21 采纳 +15 / PB-22 投票声誉** | PB-10 / PB-11 + PB-17 + PB-20 | 计分靠 Q&A 事件 + 查问题引用 + 账户 | （W-28 注：S2 启动时 S1 的 PB-10 尚未收口，重叠事实与处置见 sprint-2.md §十）
| **PB-24 发起悬赏** | PB-17 + PB-20 | 需课程归属（REP-1007）与可冻结余额 |
| PB-25 结算/退款 | PB-24 + PB-10 | 采纳事件触发结算，到期触发退款 |
| PB-26 排行榜 | PB-20 | 读账户与周期流水 |
| **PB-31/32/33 搜索投影** | Q&A 事件族（PB-06/09/10/13） | 投影由 `QuestionPosted`/`AnswerSubmitted`/`AnswerAccepted`/`ContentDeleted` 驱动 |
| **PB-34/35/36 通知** | PB-09/10/14/25/23 + PB-15 | 通知由回答/采纳/认证/悬赏/徽章/评论事件驱动 |
| PB-37 E2E 与覆盖率 | PB-31 + PB-36 | 端到端链路需搜索与通知就绪 |
| **PB-46 compose 一键部署** | PB-40/42/44/47 | 发布门槛要求全部 S4 项就绪 |
| PB-41/43/45（Could） | — | 容量富余才拉入；v1.0 交付范围外，延后说明见 product-backlog（W-56 补） |

## 3. 与 V3 §5.5 的对应

- V3 §5.5 要求「按依赖关系排出实现顺序，识别可并行项」。本图同时给出：
  - **串行主轴**：S0 → S1 → S2 → S3 → S4（受跨上下文事件契约约束）；
  - **可并行簇**：
    - S1 内：`PB-12/13/15/16` 可与 `PB-09/10` 并行（均依赖 PB-06/08，互不依赖）；
    - S2 内：`PB-23/26/27/28` 可与 `PB-24/25` 并行（前者读账户，后者走悬赏结算）；
    - S3 内：`PB-31/33`（搜索/推荐）与 `PB-34/35/36`（通知）可并行，二者只在 `PB-37` 汇合。
- 维护约定：新增/调整 PBI 时，**同时更新本图与第 2 节表格**；若某 PBI 的前置被移出迭代，需在 `s4-deferred-items-decision.md` 记录影响面。
