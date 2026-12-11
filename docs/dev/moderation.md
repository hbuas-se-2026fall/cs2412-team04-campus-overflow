# 举报审核中心

> 第一批（`feat/moderation-core`）做后端闭环：举报、管理员队列、处理/驳回、通知与审计。
> 第二批（`feat/moderation-ui`）补前端举报入口与管理审核台，并修复 AI 助教回答不能被举报的问题。

## 1. 权限

- 任意登录用户可举报**自己可见**的问题/回答/评论。
- 课程内容仅课程成员或管理员可举报；公开问题登录后即可举报。
- 管理员可查看队列、处理或驳回；普通用户访问 `/api/v1/admin/reports` 返回 403。

## 2. 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/v1/reports` | 提交举报；body：`targetType`（QUESTION/ANSWER/COMMENT）、`targetId`、`reason`（SPAM/ABUSE/OFF_TOPIC/OTHER）、`detail`（可选，≤500 字） |
| `GET` | `/api/v1/admin/reports?status=PENDING&page=1&size=20` | 管理员队列；status 可省略表示全部 |
| `POST` | `/api/v1/admin/reports/{id}/handle` | body：`decision`（RESOLVE/DISMISS）、`note`（可选，≤500 字） |

举报创建成功返回 `201 {"id": ...}`；处理成功返回 `204`。

## 3. 状态机

```text
PENDING ──RESOLVE──> RESOLVED
   └─────DISMISS──> DISMISSED
```

- 同一举报人同一内容只允许一条 `PENDING`（重复提交返回 `QA-2004`）。
- 已处理举报不能再次处理（`QA-2005`）。
- 本批不直接删除内容；审核结论只记录，内容处置由第二批/管理员后续操作完成。

## 4. 通知与审计

- 处理完成后向举报人发送站内通知 `REPORT_HANDLED`：
  - RESOLVED：你的举报已处理
  - DISMISSED：你的举报未通过审核
- 审计动作：
  - `REPORT_CREATED` 提交举报
  - `REPORT_RESOLVED` 处理举报
  - `REPORT_DISMISSED` 驳回举报
- 审计动作可在 `/admin` 最近审计和 `/admin/audit` 中按动作筛选查看。

## 5. 前端（第二批）

- 问题详情页的问题、回答、评论/回复操作区均有「举报」入口（`ReportButton`）：选择原因、可选补充说明（≤500 字），提交后变「已举报」。
- 管理端 `/admin/reports` 举报审核台（入口在 `/admin` 用户管理页）：
  - 状态筛选：待处理 / 已处理 / 已驳回 / 全部；分页每页 20 条。
  - 展示目标问题、目标类型与 ID、举报人、被举报人、原因与说明、处理人和备注。
  - 「处理」弹窗可标记已处理（RESOLVE）或驳回（DISMISS），可选处理备注。
- AI 助教回答同样可以被举报。
- 错误码文案见 `frontend/src/errors.ts`：`QA-1004/1019/1023/1024/2004/2005` 等。

## 6. AI 助教作为被举报人

- AI 助教使用系统账号 `-100`（`SystemAccounts.AI_ASSISTANT_ID`），不在用户表里。
- `Report.open` 允许 `targetAuthorId = -100`（只拒绝 `0`），管理员队列中显示为「AI助教」，不再出现 `用户#-100`。
- 背景：AI 分支合并后，原校验 `targetAuthorId <= 0` 会把举报 AI 回答误判为非法对象（`QA-1024`）。

## 7. 测试

- 领域：`ReportTest` 覆盖状态机、重复处理、非管理员、说明超长、AI 系统账号可被举报。
- 通知：`NotificationProjectorTest` 覆盖 `REPORT_HANDLED` 幂等与两种结论。
- 集成：`CampusOverflowFlowIT#举报审核中心全链路` 覆盖举报、重复、权限、队列、AI 建议生成/反馈、内容快照变更、处理、审计与通知。
- 前端：`ReportButton` 2 个用例、`AdminReportsPage` 4 个用例（处理、AI 建议反馈、筛选、加载失败）。
- 本地烟测：问题/回答/评论三类目标均实测通过，通知与审计可查。

## 8. AI 初审建议（第 3 批 3A）

> 分支：`feat/moderation-ai-advisor`。3A 只实现“只读建议 + 管理员反馈”，不接真实大模型。

- 举报创建时保存内容快照（SHA-256 + 1000 字摘要）并发布 `ReportCreatedEvent`；
- 管理审核台检测举报后内容是否被编辑；已修改时同时展示举报时快照与当前内容快照；
- bootstrap 的 `ReportAiAdviceListener` 异步消费事件，当前使用 `RULE_V1` 本地规则生成建议；
- 建议字段：建议原因、风险等级、置信度、摘要、证据、模型/prompt 版本；
- 管理审核台 `/admin/reports` 展示 AI 建议，管理员可“采纳/推翻”记录反馈；
- `POST /api/v1/admin/reports/{id}/ai-advice/feedback` 记录反馈，**不改变举报处理结果**；
- AI 建议失败/超时/未生成不影响举报创建与人工处理；审计动作：
  `AI_ADVICE_GENERATED`、`AI_ADVICE_FAILED`、`AI_ADVICE_ACCEPTED`、`AI_ADVICE_OVERRIDDEN`；
- 历史举报迁移后标记为 `SKIPPED`，管理端显示“无 AI 建议”。

3A 的本地规则只是链路占位；3B 再接真实智谱模型、AI 回答专项审查和被举报人整改建议。

## 9. 整改建议与申诉（第 3 批 B）

- 管理员对 **RESOLVED** 举报可生成整改建议草稿（优先 AI，失败回退模板），编辑并显式发送；发送后给被举报人站内通知，不暴露举报人；
- 被举报对象是 AI 助教（`-100`）时只生成管理员可见的 `INTERNAL` 维护单，不发送给普通用户；
- 被举报人通过通知链接 `/appeals/{reportId}` 查看处理结论和整改建议，可提交一次申诉/修改后复核；
- 管理员可维持或推翻申诉，结果通知被举报人并写入审计；
- 接口：
  - `POST /api/v1/admin/reports/{id}/guidance/generate`
  - `PUT /api/v1/admin/reports/{id}/guidance`
  - `POST /api/v1/admin/reports/{id}/guidance/send`
  - `GET /api/v1/reports/{id}/appeal`
  - `POST /api/v1/reports/{id}/appeals`
  - `POST /api/v1/admin/reports/{id}/appeal/handle`
- AI 不自动发送整改建议；发送动作必须由管理员显式触发。

## 10. 课程教师/助教趋势与 FAQ 草稿

- 课程教师/助教/管理员可查看本课程近 7/30 天匿名举报趋势：
  - 总数、待处理/已处理/已驳回
  - 按原因分布
  - 被举报最多的问题
- 可生成 FAQ/公告草稿：只基于匿名统计，不包含举报人、举报原文；教师确认后再发布。
- 接口：
  - `GET /api/v1/courses/{id}/report-trends?days=30`
  - `POST /api/v1/courses/{id}/report-faq-draft?days=30`
- 学生访问返回 `ID-3004`；教师/助教/管理员可用。
- 前端入口：课程成员管理页「举报趋势与 FAQ」。

## 11. 已知限制

- 内容隐藏/删除、举报统计、申诉不在本批。
- 防重复依赖应用层检查；极端并发双击仍可能产生两条 PENDING，后续可加数据库部分唯一约束。
- 已处理举报仅记录结论，不自动删除/隐藏被举报内容。
- 3A 的 AI 建议是规则版，不具备真实语义判断能力；真实模型接入前不要把建议当作自动结论。
