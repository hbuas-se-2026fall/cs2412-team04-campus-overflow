# 审计日志查看（管理端）

> 功能范围：审计查看模块 1–3。只读，不修改 `audit_log`。
> 入口：管理员登录后进入 `/admin`，在「最近审计」面板点「查看全部」进入 `/admin/audit`。

## 1. 权限与数据来源

- 后端接口挂在 `/api/v1/admin/**`，仅全局 `ADMIN` 可访问；学生 403，未登录 401。
- 数据来自 `audit_log`（`JdbcAuditTrail` 只追加写入），查询时左连接 `id_user` 取操作人昵称。
- 时间列为 UTC 存储，接口返回 ISO Instant，前端按本地时区展示。

## 2. 页面

| 路由 | 内容 |
| --- | --- |
| `/admin` | 用户管理页底部「最近审计」面板：最近 20 条，含「查看全部」入口 |
| `/admin/audit` | 完整审计页：分页、页码跳转、动作/操作人/时间筛选、空态、错误重试、返回用户管理 |

筛选条件与页码写入 URL（如 `/admin/audit?action=LOGIN_SUCCESS&actor=系统管理员&page=2`），刷新或分享链接可复现。时间输入使用 `datetime-local`（本地时间），请求前转换为 ISO Instant。

## 3. 接口

```http
GET /api/v1/admin/audit?page=1&size=20
    &action=LOGIN_SUCCESS
    &actor=系统管理员
    &from=2026-12-10T00:00:00Z
    &to=2026-12-10T23:59:59Z
```

| 参数 | 必填 | 说明 |
| --- | --- | --- |
| `page` | 否 | 页码，默认 1；小于 1 按 1 |
| `size` | 否 | 每页条数，默认 20；统一分页上限 50 |
| `action` | 否 | 动作码精确匹配（见下表） |
| `actor` | 否 | 操作人昵称或学号/工号模糊匹配（`display_name` / `username`） |
| `from` | 否 | 起始时间（ISO Instant，含） |
| `to` | 否 | 结束时间（ISO Instant，含） |

返回 `PageResult<AuditEntryView>`：

```json
{
  "items": [
    {
      "id": 62,
      "createdAt": "2026-12-10T02:37:46.875291Z",
      "action": "LOGIN_SUCCESS",
      "actorId": 1,
      "actorName": "系统管理员",
      "targetType": "USER",
      "targetId": "1",
      "detail": "admi****01"
    }
  ],
  "total": 66,
  "page": 1,
  "size": 20
}
```

## 4. 中文动作名

前端 `src/lib/auditActions.ts` 维护动作码 → 中文名；表格展示中文名，`title` 保留原始动作码，未知动作回退显示原始码。

| 动作码 | 中文名 |
| --- | --- |
| `LOGIN_SUCCESS` | 登录成功 |
| `LOGIN_FAILURE` | 登录失败 |
| `USER_REGISTERED` | 用户注册 |
| `USER_VERIFIED` | 用户认证 |
| `STAFF_CREATED` | 创建教职工 |
| `ROLE_CHANGED` | 修改全局角色 |
| `DISABLE_USER` | 禁用账号 |
| `REPORT_CREATED` | 提交举报 |
| `REPORT_RESOLVED` | 处理举报 |
| `REPORT_DISMISSED` | 驳回举报 |
| `AI_ADVICE_GENERATED` | 生成 AI 建议 |
| `AI_ADVICE_FAILED` | AI 建议失败 |
| `AI_ADVICE_ACCEPTED` | 采纳 AI 建议 |
| `AI_ADVICE_OVERRIDDEN` | 推翻 AI 建议 |
| `AI_ADVICE_BACKFILL_QUEUED` | 排队补 AI 建议 |
| `GUIDANCE_GENERATED` | 生成整改建议 |
| `GUIDANCE_DRAFTED` | 编辑整改建议 |
| `GUIDANCE_SENT` | 发送整改建议 |
| `REPORT_APPEALED` | 提交举报申诉 |
| `APPEAL_UPHELD` | 维持申诉原结论 |
| `APPEAL_OVERTURNED` | 推翻申诉原结论 |
| `COURSE_ROLE_ASSIGNED` | 课程角色任命 |
| `COURSE_TEACHER_TRANSFERRED` | 课程教师改派 |
| `COURSE_MEMBER_REMOVED` | 移除课程成员 |
| `QUESTION_POSTED` | 发布问题 |
| `QUESTION_EDITED` | 编辑问题 |
| `QUESTION_DELETED` | 删除问题 |
| `ANSWER_ACCEPTED` | 采纳回答 |
| `ANSWER_DELETED` | 删除回答 |
| `BOUNTY_OPEN` | 发起悬赏 |
| `BOUNTY_AWARD` | 悬赏结算 |
| `BOUNTY_CLOSE` | 关闭悬赏 |

## 5. 测试与验收

- 前端：`AdminAuditPanel.test.tsx`（面板/空态/错误/查看全部）、`AdminAuditPage.test.tsx`（分页/跳转/筛选/中文名/空态/错误/重置）。
- 后端：`CampusOverflowFlowIT` 覆盖审计分页与权限、动作/操作人/时间筛选。
- CI：`前端构建`、`后端构建与验证`、`部署配置校验` 必须全绿。
- 已知限制：
  - offset 分页在翻页期间有新审计插入时，可能重复上一页最后一条；审计只读场景可接受。
  - `actor` 为模糊匹配，输入 `%` 等字符会按 LIKE 通配处理；仅管理员可用，无写入风险。
  - 时间筛选为闭区间 `[from, to]`，前端输入的分钟精度按该分钟起点计算。
