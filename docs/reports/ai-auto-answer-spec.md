# AI 自动回答（AI 助教 · 智谱 GLM）PO 需求拍板与跨模块契约

> **分支**：`feat/ai-auto-answer`（基于 `origin/develop` `c684ee7`）  
> **PO**：魏志国（`2123345397-star`）  
> **状态**：PO 规格与配置底座已冻结；前后端与测试可按本契约直接并行开发。

---

## 一、核心业务规则（PO 拍板，各模块统一遵守）

1. **内置系统账号**：
   - `username`：`ai_assistant`（可通过 `co.ai.bot-username` 配置）
   - `displayName`：`AI 助教`
   - 该账号仅用于系统自动生成参考回答，不用于人工前台登录提问。
2. **触发时机与幂等**：
   - 仅当**新建问题事务提交后**触发异步生成（`@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async`），**严禁阻塞 `POST /api/v1/questions` 同步请求**；
   - **每道题最多生成 1 条 AI 回答**（重放、编辑问题、重复事件均不得产生第 2 条 AI 回答）。
3. **声誉、徽章、悬赏与采纳边界（防刷护栏）**：
   - AI 回答携带布尔标记 `aiGenerated = true`（表字段建议 `qa_answer.is_ai_generated`）；
   - **不可采纳**：调用采纳接口指向 AI 回答时拒绝（建议 `422 QA-1022`：「AI 参考回答不可作为最终采纳答案」）；
   - **不可教师认证**：教师/助教不得对 AI 回答打「教师认证」标记（同样 `422` 拒绝）；
   - **不进声誉体系**：AI 账号发帖与收到投票均**不产生声誉变更、不授予 `FIRST_ANSWER` 等徽章、不参与悬赏发放、不出现在声誉排行榜**。
4. **队列隔离与失败降级**：
   - AI 调用走独立异步任务 + 超时熔断，**禁止接入 `OutboxRelay` 的 `question:<id>` 串行死信分区**，以免外部大模型限流（`429`）或超时冻结正常的搜索投影与声誉记账；
   - `co.ai.enabled=false` 或 `CO_AI_API_KEY` 为空、或外部 HTTP 超时/异常时，仅记录 `WARN` 日志并静默跳过，**不得影响学生提问及常规问答主流程**。

---

## 二、内置免费 AI 接入规范（智谱 BigModel GLM）

配置键已统一固化在 `backend/co-bootstrap/src/main/resources/application.yml` 与 `deploy/.env*.example` / `deploy/docker-compose*.yml`：

| 配置项（`co.ai.*`） | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `co.ai.enabled` | `CO_AI_ENABLED` | `false` | 功能开关（CI 与无 Key 环境必须保持 `false`） |
| `co.ai.provider` | — | `zhipu-glm` | 默认内置提供方标识 |
| `co.ai.base-url` | `CO_AI_BASE_URL` | `https://open.bigmodel.cn/api/paas/v4` | OpenAI 兼容根地址（拼接 `/chat/completions`）；离线演示可切本地 Ollama `http://host.docker.internal:11434/v1` |
| `co.ai.api-key` | `CO_AI_API_KEY` | 空 | 智谱开放平台 API Key，**只准从环境变量注入，严禁提交到 Git** |
| `co.ai.model` | `CO_AI_MODEL` | `glm-4-flash` | 智谱免费模型标识 |
| `co.ai.timeout-ms` | `CO_AI_TIMEOUT_MS` | `15000` | HTTP 请求超时（毫秒） |
| `co.ai.max-tokens` | `CO_AI_MAX_TOKENS` | `800` | 单条参考回答最大生成 Token 数 |
| `co.ai.bot-username` | `CO_AI_BOT_USERNAME` | `ai_assistant` | 系统 AI 账号用户名 |
| `co.ai.rag-top-k` | `CO_AI_RAG_TOP_K` | `3` | 简易 RAG 检索相似校内问答条数上限 |

**HTTP 调用契约（`RestClient` 实现，无需引入额外 SDK）**：
- `POST {base-url}/chat/completions`
- Header：`Authorization: Bearer ${CO_AI_API_KEY}`、`Content-Type: application/json`
- Body：`{"model":"glm-4-flash","messages":[{"role":"system","content":...},{"role":"user","content":...}],"max_tokens":800,"temperature":0.4,"stream":false}`

---

## 三、前后端协同契约与 5 人大板块分工

| 成员 | 负责板块 | 具体交付契约 |
| --- | --- | --- |
| **魏志国** | **PO 拍板 + 配置规范 + 联调收口** | 已定版本文档、`application.yml` 中 `co.ai.*` 配置键与 `deploy/` 环境变量模板；后续负责合入 `develop` 与补齐答辩展示口径 |
| **刘俊琒** | **后端数据底座 & 声誉防刷护栏** | 1. 幂等初始化 `ai_assistant`（「AI 助教」）系统账号；<br>2. `qa_answer` 迁移新增 `is_ai_generated` 字段，`Answer` / `AnswerView` 对外返回 `aiGenerated: boolean`；`AnswerCommandService` 提供系统 AI 回答写入方法（绕过课程成员发帖限制 `QA-3007` 且强制单题唯一），并在 `accept`/`endorse` 拦截 AI 回答；<br>3. `co-reputation` 过滤 `ai_assistant` 账号的声誉、徽章、悬赏与排行榜；补单测与 `ArchitectureTest` |
| **陈明哲** | **AI 服务接入 + 异步 RAG 编排 + CI 隔离** | 1. 仅在 `co-bootstrap` 装配跨上下文组件（符合 `ArchitectureTest`）：绑定 `@ConfigurationProperties(prefix = "co.ai")`，实现基于 `RestClient` 的智谱 GLM 客户端；<br>2. 监听提问 `AFTER_COMMIT` + `@Async` 拉取课程名、标签与 `co-discovery` Top-K 相似问答拼 Prompt（简易 RAG）后落库；<br>3. 确保 CI（`CO_AI_ENABLED=false`）与 Compose 在无 Key 时照常启动全绿 |
| **房国栋** | **全前端 AI 展示 & 自动刷新体验** | 1. `types.ts` 的 `Answer` 扩展 `aiGenerated?: boolean`；<br>2. `QuestionDetailPage.tsx` 为 AI 回答展示醒目标签 **「AI 参考回答 · 仅供参考」**，屏蔽 AI 回答的采纳/认证操作；<br>3. 新提问进入详情页时若暂无 AI 回答，做 15 秒短窗口轻量轮询（每 3 秒刷新一次，出现即停），补 Vitest 用例 |
| **青岑** | **AI 链路测试 & 真实模型实测** | 1. 在 `co-bootstrap` 补 Mock AI Server 集成测试（毫秒响应、异步写入、500/超时降级、防重复、声誉守恒）；<br>2. 使用真实智谱 `glm-4-flash` Key 在 Docker Compose 全栈实测（含校内相似问答 RAG 与断网降级），保留录屏/截图作答辩素材 |

### 联调先后顺序
1. **最先动**：刘俊琒按本文档字段（`ai_assistant` + `aiGenerated`）先把底层字段与防刷护栏合上分支；
2. **中间并行**：陈明哲（`co-bootstrap` 接智谱 GLM + 异步 RAG）与房国栋（前端展示 + 轮询）同时并行推进；
3. **最后收口**：青岑跑 Mock IT 与真实 `glm-4-flash` 全栈验收 → 非作者交叉 Review + `mvn verify` / 前端构建全绿 → 魏志国合入 `develop`。
