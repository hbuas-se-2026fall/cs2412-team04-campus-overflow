# 产品待办列表 Product Backlog（C1）

> 项目：CampusOverflow 校园问答平台　｜　PO：魏志国　｜　48 条 PBI（PB-01～48），合计 160 SP
> 优先级采用 MoSCoW（Must / Should / Could / Won't）。状态以 GitHub Issue 为准（详见 [board-sync](../../backlog/board-sync-2026-11-17.md)）：
> 44 完成 / 3 不做（v1.1 候选）/ 1 Won't。验收标准列给出 Gherkin 摘要，完整场景见 `docs/backlog/stories/*.feature`；
> 无独立 feature 的条目以领域/应用/接口测试或报告为验收依据（真实存在，见 [原文映射表](../../backlog/product-backlog.md)）。

## 表 6　产品待办列表

| ID | 用户故事 | 验收标准（Given-When-Then 摘要） | 优先级 | 故事点 | Sprint | 状态 | 负责人 | Issue |
| --- | --- | --- | --- | ---: | --- | --- | --- | --- |
| PB-01 | 搭建团队私有仓库与分支保护 | Given 组织仓库已建；When 配置 develop/main 保护；Then 禁直推/强推且需 Approve | Must | 3 | S0 | 完成 | 陈明哲/刘俊琒 | #27 |
| PB-02 | 本地环境一键启动与冒烟 | Given JDK21/Maven/Node 就绪；When `mvn clean test`；Then 全绿并可启动 | Must | 2 | S0 | 完成 | 房国栋 | #28 |
| PB-03 | DDD 事件风暴与统一语言 | Given 业务域确定；When 事件风暴；Then 产出 4 上下文/词汇表/事件目录 | Must | 3 | S0 | 完成 | 陈明哲/青岑 | #29 |
| PB-04 | 渐进式 CI 质量门禁 | Given ci.yml；When PR 触发；Then 按模块渐进检查且 ADR-009 落地 | Must | 2 | S0 | 完成 | 陈明哲 | #30 |
| PB-05 | 注册、登录与加入课程 | Given 合法学号/工号；When 注册登录并加入课程；Then 成功且密码/昵称/邮箱校验完备 | Must | 3 | S0 | 完成 | 魏志国 | #31 |
| PB-06 | 发布带标签与课程的问题 | Given 已登录；When 提交标题≥10字、正文≥20字、1–5标签；Then 出现在列表首位 | Must | 5 | S1 | 完成 | 刘俊琒 | #32 |
| PB-07 | 分页浏览问题列表 | Given 有多条问题；When 打开列表/翻页；Then 分页返回、空列表有提示 | Must | 3 | S1 | 完成 | 刘俊琒 | #33 |
| PB-08 | 查看问题详情 | Given 问题存在；When 打开详情；Then 展示正文/回答，删除或越权问题不可见 | Must | 2 | S1 | 完成 | 刘俊琒 | #34 |
| PB-09 | 回答未删除的问题 | Given 问题未删除；When 提交≥阈值正文；Then 回答落库，已删除问题拒答 | Must | 3 | S1 | 完成 | 魏志国 | #35 |
| PB-10 | 采纳最佳答案 | Given 提问者且未采纳；When 采纳；Then 答案置顶、回答者 +15 声誉 | Must | 5 | S1→S2 | 完成 | 魏志国 | #36 |
| PB-11 | 问题/回答投票、改投与撤销 | Given 登录用户；When 赞/踩/改投/撤销；Then 计数正确、同人限一票 | Must | 5 | S1 | 完成 | 青岑 | #37 |
| PB-12 | 编辑问题与回答 | Given 作者或课程教师；When 编辑；Then 内容更新，越权/已删被拒 | Must | 3 | S1 | 完成 | 刘俊琒 | #38 |
| PB-13 | 软删除问题与回答 | Given 作者/教师且符合条件；When 删除；Then 回答随之不可见、回答数递减 | Must | 3 | S1 | 完成 | 刘俊琒 | #39 |
| PB-14 | 教师认证优质回答 | Given 管理者；When 认证；Then 回答标优，重复/越权拒绝 | Should | 2 | S1→S2 | 完成 | 魏志国 | #40 |
| PB-15 | 评论与一层回复 | Given 登录用户；When 评论问题/回答；Then 评论按时间显示 | Must | 3 | S1 | 完成 | 青岑 | #41 |
| PB-16 | 热门标签浏览 | Given 有标签；When 查热门标签；Then limit 1–50 返回有序列表 | Should | 1 | S1 | 完成 | 青岑 | #42 |
| PB-17 | QaQueryApi 查询问题引用 | Given 问题ID；When 查询；Then 返回引用视图（QaQueryApiImplTest 4 条） | Must | 1 | S1 | 完成 | 刘俊琒 | #43 |
| PB-18 | 行走骨架与空监听器 | Given 事件监听骨架；When 构建；Then 空实现可编译、CI 通过 | Must | 1 | S1 | 完成 | 陈明哲 | #44 |
| PB-19 | 前端编辑/删除/评论与错误提示 | Given 前端页面；When 操作；Then 交互可用、错误提示友好 | Should | 3 | S1 | 完成 | 房国栋 | #45 |
| PB-20 | 开立声誉账户 | Given 用户注册；When 开立；Then 账户初始 1000/0（教师）/0（学生） | Must | 3 | S2 | 完成 | 刘俊琒 | #46 |
| PB-21 | 采纳 +15 声誉记账 | Given 采纳事件；When 处理；Then 回答者 +15、幂等 | Must | 5 | S2 | 完成 | 魏志国 | #47 |
| PB-22 | 投票声誉与每日上限 | Given 赞+10/踩−2/改投−12；When 超每日 200；Then 截断且记账 | Must | 5 | S2 | 完成 | 魏志国 | #48 |
| PB-23 | 里程碑徽章 | Given 声誉达阈值；When 结算；Then 授徽章、不重复 | Should | 3 | S2 | 完成 | 刘俊琒 | #49 |
| PB-24 | 发起悬赏与冻结积分 | Given 教师 1000 可用；When 发 50 分/7 天；Then 可用 950、冻结 50 | Must | 5 | S2 | 完成 | 青岑 | #50 |
| PB-25 | 悬赏结算与到期退款 | Given 悬赏 OPEN；When 采纳/到期；Then 结算 +50 或退款、状态正确 | Must | 5 | S2 | 完成 | 青岑 | #51 |
| PB-26 | 周/月/学期/总排行榜 | Given 声誉流水；When 查各周期；Then 榜单有序、周期正确 | Should | 5 | S2 | 完成 | 魏志国 | #52 |
| PB-27 | 声誉档案与流水 | Given 用户；When 查自己档案；Then 流水可见，查他人 403 | Must | 3 | S2 | 完成 | 魏志国 | #53 |
| PB-28 | 每日对账结果查看 | Given 定时任务；When 对账；Then mismatches 可查、可造 1 归零 | Should | 2 | S2 | 完成 | 陈明哲 | #54 |
| PB-29 | 悬赏对话框与个人声誉主页 | Given 前端；When 操作；Then 悬赏/主页交互可用 | Should | 3 | S2 | 完成 | 房国栋 | #55 |
| PB-30 | Reputation 应用层单元测试 | Given 领域逻辑；When `mvn test`；Then 用例数与覆盖达标 | Must | 3 | S2 | 完成 | 刘俊琒/魏志国 | #56 |
| PB-31 | 中英文搜索与筛选排序 | Given `q=红黑树`；When 搜索；Then `total=2` 命中，单字 422 `DIS-1001` | Must | 5 | S3 | 完成 | 青岑 | #57 |
| PB-32 | 搜索投影幂等更新 | Given 同一事件投递两次；When 投影；Then 只生效一次 | Must | 5 | S3 | 完成 | 刘俊琒 | #58 |
| PB-33 | 相关问题推荐 | Given 问题详情；When 查相关；Then 返回有序列表（Related count:1） | Should | 3 | S3 | 完成 | 青岑 | #59 |
| PB-34 | 站内通知（回答/采纳/认证/悬赏/徽章） | Given 事件；When 投影；Then 同一事件不重复、只通知相关人 | Must | 5 | S3 | 完成 | 房国栋 | #60 |
| PB-35 | @提及提醒 | Given 评论含 @昵称；When 解析；Then 每人提醒一次、高亮 | Should | 3 | S3 | 完成 | 房国栋 | #61 |
| PB-36 | 通知列表与已读 | Given 未读通知；When 单条/全部已读；Then 未读数正确、他人通知不可改 | Must | 3 | S3 | 完成 | 房国栋 | #62 |
| PB-37 | 端到端测试与覆盖率 | Given `mvn verify`；Then `CampusOverflowFlowIT` 通过、覆盖 ≥70% | Must | 3 | S3 | 完成 | 陈明哲/青岑 | #63 |
| PB-38 | demo profile 演示数据 | Given `demo` profile；When 启动；Then 加载账号/课程/问题可演示 | Should | 1 | S3 | 完成 | 青岑 | #64 |
| PB-39 | Discovery 应用层单元测试 | Given 搜索/通知逻辑；When `mvn test`；Then 用例全绿 | Must | 3 | S3 | 完成 | 青岑 | #65 |
| PB-40 | 禁用违规账号并下线 | Given ADMIN；When 禁用；Then 旧会话失效、不能登录，非 ADMIN 403 | Should | 5 | S4 | 完成 | 魏志国 | #66 |
| PB-41 | 个人资料查看与修改 | Given 登录用户；When `PATCH /users/me`；Then 学院/班级可改 | Could | 3 | S4(v1.0.4 增量) | 完成(增量) | 房国栋 | #67 |
| PB-42 | 前端体验优化（Markdown 预览/高亮） | Given 编辑器；When 输入；Then 实时预览与代码高亮 | Should | 3 | S4 | 完成(tag 后) | 房国栋 | #68 |
| PB-43 | 通知红点 SSE 实时刷新 | Given 新通知；When 推送；Then 红点实时更新 | Could | 5 | S4 | 不做(v1.1) | 房国栋 | #69 |
| PB-44 | Grafana 运维指标 | Given 指标采集；When 看板；Then 四面板 + P95 直方图可演示 | Should | 2 | S4 | 完成 | 陈明哲 | #70 |
| PB-45 | 问题列表压测与缓存 | Given k6 脚本；When 压测；Then 吞吐达标 | Could | 3 | S4 | 不做(转 tech-debt) | 陈明哲 | #71 |
| PB-46 | docker compose 一键部署 v1.0 | Given 干净环境；When `docker compose up`；Then 全栈启动、health=UP | Must | 2 | S4 | 完成 | 陈明哲 | #72 |
| PB-47 | 管理员管理页面 | Given ADMIN；When 打开管理页；Then 待认证列表/认证/建教职工/改角色可用 | Could | 3 | S4 | 完成 | 青岑 | #73 |
| PB-48 | 教师审批选课申请 | Given 选课申请；When 教师审批；Then 通过/拒绝 | Won't | 8 | — | Won't | — | #74 |

## 迭代点数合计

| 迭代 | Backlog 条目 | SP 合计 |
| --- | --- | ---: |
| Sprint 0 | PB-01 ～ PB-05 | 13 |
| Sprint 1 | PB-06 ～ PB-19 | 40 |
| Sprint 2 | PB-20 ～ PB-30 | 42 |
| Sprint 3 | PB-31 ～ PB-39 | 31 |
| Sprint 4 | PB-40 ～ PB-47 | 26（实际交付 15，见决策留痕） |
| 未排期 | PB-48（Won't） | 8 |
| **合计** | **48 条** | **160** |

> 点数口径：采用《实验指导书 V3》参考值，PB-08 经团队 Planning Poker 复估 5→2（依据只读详情页工作量），
> Sprint1 因此为 40 点而非指导书 43 点。估点记录见 [`planning-poker.md`](../../backlog/planning-poker.md)。
> S4 三条 Could 项（PB-41/43/45）未纳入 v1.0.0，处置理由见 [`s4-deferred-items-decision.md`](../../reports/s4-deferred-items-decision.md)。
