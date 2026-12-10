# 举报审核中心（后端）

> 分支：`feat/moderation-core`。第一批只做后端闭环：举报、管理员队列、处理/驳回、通知与审计；管理端页面与举报入口在第二批。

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

## 5. 测试

- 领域：`ReportTest` 覆盖状态机、重复处理、非管理员、说明超长。
- 通知：`NotificationProjectorTest` 覆盖 `REPORT_HANDLED` 幂等与两种结论。
- 集成：`CampusOverflowFlowIT#举报审核中心全链路` 覆盖举报、重复、权限、队列、处理、审计与通知。
- 本地烟测：问题/回答/评论三类目标均实测通过，通知与审计可查。

## 6. 已知限制

- 内容隐藏/删除、举报统计、申诉、AI 风险分不在本批。
- 防重复依赖应用层检查；极端并发双击仍可能产生两条 PENDING，后续可加数据库部分唯一约束。
