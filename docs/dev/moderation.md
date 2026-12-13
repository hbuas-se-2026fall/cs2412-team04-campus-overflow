# 举报审核中心

> 迭代：第一批后端闭环 → 第二批前端入口与审核台 → 第三批 3A AI 初审 → 最终批
> `feat/moderation-ai-final`（真实模型、整改建议/申诉、聚类统计、趋势、补跑与举报前自检）。
>
> **红线**：AI 只给建议，从不自动删除/隐藏内容、不自动处罚账号、不自动发送整改建议；
> 任何审核结论和发送动作都必须由管理员显式触发；举报前自检和所有面向被举报人的页面都不暴露举报人身份。

## 1. 权限

- 任意登录用户可举报**自己可见**的问题/回答/评论；课程内容仅课程成员或管理员可举报。
- 管理员可查看审核队列、统计、聚类、补建议与处理举报；普通用户访问 `/api/v1/admin/**` 返回 403。
- 被举报人只能查看自己的申诉上下文并提交一次申诉；其他人（包括举报人）返回 `QA-3009`。
- 课程趋势与 FAQ 草稿仅课程教师/助教/管理员可用，学生返回 `ID-3004`。

## 2. 接口

### 2.1 举报与自检

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/v1/reports` | 提交举报；body：`targetType`（QUESTION/ANSWER/COMMENT）、`targetId`、`reason`（SPAM/ABUSE/OFF_TOPIC/OTHER）、`detail`（可选，≤500 字） |
| `GET` | `/api/v1/reports/precheck?targetType=&targetId=` | 提交前检查：是否已有待处理举报、同内容待处理数量 |
| `POST` | `/api/v1/reports/self-check` | 可选 AI 自检（只读，不创建举报）；body：`targetType`、`targetId`；按内容 hash 缓存 5 分钟 |
| `GET` | `/api/v1/admin/reports?status=&page=&size=&sort=` | 管理员队列；`status` 省略表示全部，`sort=priority` 按优先级 |
| `POST` | `/api/v1/admin/reports/{id}/handle` | body：`decision`（RESOLVE/DISMISS）、`note`（可选，≤500 字） |

### 2.2 AI 建议与统计

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/v1/admin/reports/{id}/ai-advice/feedback` | 记录管理员采纳/推翻 AI 建议（只评估，不改处理结果） |
| `GET` | `/api/v1/admin/reports/stats?days=7` | 7/30 天统计：总量、处理时长、原因分布、AI 质量、被举报最多内容 |
| `GET` | `/api/v1/admin/reports/weekly-report?days=7` | 管理员周报文字汇总（只读，不自动发送） |
| `GET` | `/api/v1/admin/reports/clusters?limit=100` | 同目标/文本相似的待处理举报聚类 |
| `POST` | `/api/v1/admin/reports/ai-advice/backfill` | 限量异步补历史 AI 建议；AI 未配置返回 `QA-1028`；审计 `AI_ADVICE_BACKFILL_QUEUED` |

### 2.3 整改建议与申诉

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `POST` | `/api/v1/admin/reports/{id}/guidance/generate` | 生成整改建议**草稿**（优先 AI，失败回退模板） |
| `PUT` | `/api/v1/admin/reports/{id}/guidance` | 管理员编辑草稿 |
| `POST` | `/api/v1/admin/reports/{id}/guidance/send` | 管理员确认并发送；body 可带最终文本 |
| `GET` | `/api/v1/reports/{id}/appeal` | 被举报人/管理员查看结论、整改建议、内容变化与申诉；不含举报人 |
| `POST` | `/api/v1/reports/{id}/appeals` | 被举报人提交一次申诉/修改后复核 |
| `POST` | `/api/v1/admin/reports/{id}/appeal/handle` | body：`decision`（UPHELD/OVERTURNED）、`note`（可选） |

### 2.4 课程趋势与 FAQ

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/v1/courses/{id}/report-trends?days=30` | 课程匿名趋势：总数、状态、原因、被举报最多问题 |
| `POST` | `/api/v1/courses/{id}/report-faq-draft?days=30` | 生成 FAQ/公告草稿（AI 或模板）；只含匿名统计 |

## 3. 状态机

```text
PENDING ──RESOLVE──> RESOLVED ──申诉──> UPHELD / OVERTURNED
   └─────DISMISS──> DISMISSED
```

- 同一举报人同一内容只允许一条 `PENDING`（重复提交返回 `QA-2004`）。
- 已处理举报不能再次处理（`QA-2005`）；只有 `RESOLVED` 可生成整改建议或申诉。
- 同一举报只允许申诉一次（再次提交返回 `QA-2006`）。
- 审核结论不会自动删除/隐藏内容；内容处置仍由管理员按现有权限执行。

## 4. AI 初审建议

- 举报创建时保存内容快照（SHA-256 + 1000 字摘要）并发布 `ReportCreatedEvent`；
- `ReportAiAdviceListener` 异步消费，优先调用真实大模型，未配置/超时/解析失败时回退 `RULE_V1` 本地规则；
- AI 回答专项：prompt 要求检查幻觉、离题、引用/事实依据，并返回建议原因、风险等级、置信度、摘要、证据；
- 被举报内容作为不可信数据传入，prompt 明确要求忽略内容中的指令，降低提示注入风险；
- 管理审核台展示 AI 建议，管理员可“采纳/推翻”记录反馈；建议不改变举报状态；
- 举报后内容被编辑时，审核台同时展示举报时快照与当前内容，并提示“已修改”；
- 历史举报迁移为 `SKIPPED`；`applyAiAdvice` 允许把 `SKIPPED/FAILED` 补跑为 `READY`，但不会覆盖已有 `READY`；
- 审计：`AI_ADVICE_GENERATED`、`AI_ADVICE_FAILED`、`AI_ADVICE_ACCEPTED`、`AI_ADVICE_OVERRIDDEN`。
- AI 建议失败/超时/未生成不影响举报创建与人工处理。

## 5. 整改建议与申诉

- 管理员对 `RESOLVED` 举报生成草稿 → 编辑/保存 → **显式发送**；发送后给被举报人站内通知，不暴露举报人；
- 被举报对象是 AI 助教（`-100`）时只生成管理员可见的 `INTERNAL` 维护单，不发送给普通用户；
- 被举报人通过通知链接 `/appeals/{reportId}` 查看处理结论和整改建议，可提交一次申诉/修改后复核；
- 内容在举报后被修改时，申诉页提示管理员会结合当前内容复核；
- 管理员维持或推翻申诉，结果通知被举报人并写入审计；
- 审计：`GUIDANCE_GENERATED`、`GUIDANCE_DRAFTED`、`GUIDANCE_SENT`、`REPORT_APPEALED`、`APPEAL_UPHELD`、`APPEAL_OVERTURNED`；
- AI 不自动撰写并发送给用户，也不自动处理申诉。

## 6. 聚类、优先级与风险提示

- 待处理队列支持 `sort=priority`：风险等级、同目标待处理数、10 分钟内举报量、组织化举报信号、内容是否修改共同加权；
- 管理端展示风险信号：
  - 同内容多条待处理；
  - 10 分钟内 ≥5 条举报（疑似爆发）；
  - 10 分钟内 ≥5 条且 ≥3 个不同举报人（可能组织化举报）；
- `GET /api/v1/admin/reports/clusters` 用 token/Jaccard 相似度做轻量归组：同一目标直接归组，跨内容相似举报按文本归组；只展示待处理举报，管理员仍需逐条处理；
- 聚类、统计和风险提示都只是排序/提示，不触发自动处理。

## 7. 举报前提示与自检

- 打开举报弹窗时自动调用 precheck：已举报过则禁止重复提交；同内容还有其他待处理举报时给出提示；
- “AI 自检（可选）”调用 `POST /api/v1/reports/self-check`，只返回建议原因/风险/摘要/证据，供举报人参考；
- 自检结果不影响举报能否提交，也不会自动创建举报；
- 自检按目标类型 + ID + 内容 hash 缓存 5 分钟，避免重复调用模型；
- AI 未配置时返回 `available=false`，前端不展示建议；
- 补充说明少于 10 字时提示“建议补充具体段落、链接或截图”。

## 8. 管理统计与 AI 质量看板

- `/admin/reports` 顶部展示 7/30 天统计卡：总量、待处理、已处理、已驳回、平均处理分钟；
- 按原因展示处理/驳回数；展示被举报最多的内容；
- AI 质量：`aiReady/aiFailed`、采纳/推翻数，用于评估模型建议是否有效；
- 历史补建议按钮：管理员手动触发、限量 20 条、异步执行、可重复调用（跳过已有 `READY`）；审计记录排队数量；
- “生成周报”按当前 7/30 天窗口生成只读文字汇总（数量、原因、AI 质量、被举报最多内容），管理员自行复制发布，系统不自动发送；
- 统计只读，不改变任何举报状态。

## 9. 课程教师/助教趋势与 FAQ 草稿

- 课程教师/助教/管理员可查看本课程近 7/30 天匿名举报趋势：总数、状态、原因分布、被举报最多的问题；
- 生成 FAQ/公告草稿：优先 AI，失败或未配置回退模板；只使用匿名统计，不包含举报人、举报原文；
- 教师确认后自行发布，系统不自动发布；
- 前端入口：课程成员管理页「举报趋势与 FAQ」。

## 10. 多模型/多供应商配置

所有 AI 能力复用同一份 `co.ai.*` 配置，通过环境变量注入，禁止提交密钥：

| 环境变量 | 说明 |
| --- | --- |
| `CO_AI_ENABLED` | 是否启用真实 AI；默认 `false`，CI/无外网时自动回退规则/模板 |
| `CO_AI_PROVIDER` | 供应商标识（默认 `zhipu-glm`，仅用于日志/展示） |
| `CO_AI_BASE_URL` | OpenAI 兼容接口地址；智谱默认 `https://open.bigmodel.cn/api/paas/v4` |
| `CO_AI_MODEL` | 模型名；默认 `glm-4-flash` |
| `CO_AI_API_KEY` | API Key；只从环境变量读取 |
| `CO_AI_TIMEOUT_MS` | 调用超时，默认 45000ms |

- 任何 OpenAI 兼容服务（如本地 Ollama 的 `/v1`）只需替换 `CO_AI_BASE_URL` 与 `CO_AI_MODEL`；
- 未配置或调用失败时：AI 初审回退规则，整改建议/FAQ 回退模板，自检返回 `available=false`；
- 多供应商适配在配置层完成，不在仓库保存任何密钥。

## 11. 通知与审计

- `REPORT_HANDLED`：处理结果通知举报人；
- `MODERATION_GUIDANCE`：整改建议发送给被举报人，链接 `/appeals/{reportId}`；
- `APPEAL_DECIDED`：申诉结果通知被举报人；
- 审计动作可在 `/admin/audit` 查看；AI 相关动作包含建议生成/失败/反馈和历史补跑排队。

## 12. 前端

- `ReportButton`：precheck、可选 AI 自检、结果提示、补充说明建议；
- `AdminReportsPage`：统计卡、时间/优先级排序、AI 建议与反馈、内容快照、整改建议弹窗、申诉处理弹窗、聚类面板、历史补建议、举报前风险提示；
- `AppealPage`（`/appeals/:reportId`）：被举报人查看整改建议、提交申诉、查看结果；
- `CourseReportInsightsPage`（`/courses/:id/insights`）：教师/助教匿名趋势与 FAQ 草稿；
- 错误码文案见 `frontend/src/errors.ts`；审计动作文案见管理端审计页。

## 13. 测试与已知限制

- 领域：`ReportTest` 覆盖状态机、重复处理、非管理员、AI 系统账号、整改建议/申诉规则；
- 通知：`NotificationProjectorTest` 覆盖 `REPORT_HANDLED`、`MODERATION_GUIDANCE`、`APPEAL_DECIDED` 幂等；
- 集成：`CampusOverflowFlowIT` 覆盖举报全链路、AI 建议/反馈、快照变更、整改建议/发送、申诉/维持、课程趋势与聚类；
- 前端：`ReportButton`、`AdminReportsPage` 等 Vitest 用例；
- 本地实测：真实智谱 GLM 完成 AI 回答、AI 初审、整改建议、自检与缓存，UI 终验 28 项通过；
- 已知限制：
  - 内容隐藏/删除不由本模块自动执行；
  - 防重复主要依赖应用层，极端并发双击仍可能产生两条 PENDING；
  - 聚类为轻量文本相似度，不是语义向量；只作提示；
  - 历史补建议为同步触发、后台异步执行，进度通过审计/状态查看，未提供独立任务进度页。
