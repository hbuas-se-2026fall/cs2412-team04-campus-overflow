# AI 自动回答（AI 助教 · 智谱 GLM）需求规格与实现说明

> **分支**：`feat/ai-auto-answer`（基于 `origin/develop` `e9305b8`）  
> **主导与实现**：魏志国（`2123345397-star`，功能发起、规则定版、智谱 GLM 接入与异步 RAG 编排、前端交互与轮询、测试与收口）  
> **协同参与**：刘俊琒（`Liujunfeng520`，PR #322 完成内置 AI 账号迁移、`is_ai_generated` 标记与声誉防刷护栏）  
> **PR 审阅人**：主审 **青岑**（`@qing963666`），顺带抄送陈明哲（`@cmz666-BOT`）、房国栋（`@2177023844`）

---

## 一、核心业务规则

1. **内置系统账号（已由 PR #322 落地）**：
   - 固定负 ID：`SystemAccounts.AI_ASSISTANT_ID = -100L`（避免占用 `AUTO_INCREMENT` 主键空间）
   - `username`：`ai_assistant`；`displayName`：`AI助教`；全局角色 `Role.AI`；状态 `DISABLED`（不可前台登录）。
2. **触发时机与幂等**：
   - 仅当**新建问题事务提交后**触发异步生成（`QuestionPostedForAiEvent` + `@TransactionalEventListener(phase = AFTER_COMMIT)` + `@Async("aiAnswerExecutor")`），**严禁阻塞 `POST /api/v1/questions` 同步请求**；
   - **每道题最多生成 1 条 AI 回答**：编排层调大模型前先检查 `AnswerRepository.existsAiAnswer(questionId)` 避免浪费额度，落库层 `AnswerCommandService.submitAiAnswer` 再次校验 `findAiAnswerId(questionId)` 保证幂等。
3. **声誉、徽章、悬赏、采纳与投票边界（已由 PR #322 落地）**：
   - AI 回答标记 `qa_answer.is_ai_generated = TRUE`，前端 DTO 字段为 `aiGenerated: boolean`；
   - **不可采纳、不可教师认证**（领域层拒绝并抛出 `422 QA-1022`）；
   - **不参与投票与声誉体系**：前端禁用 AI 回答投票，后端 `co-reputation` 依据 `SystemAccounts.isAi(userId)` 统一屏蔽声誉、徽章、悬赏结算与排行榜。
4. **队列隔离、隐私边界与失败降级**：
   - AI 调用运行在独立有界异步线程池 `aiAnswerExecutor` 上，**不接入 `OutboxRelay` 的 `question:<id>` 串行死信分区**，外部接口 `429` 限流或超时不会阻塞搜索投影与声誉记账；
   - **课程可见性隔离（防 RAG 越权泄露）**：公开问题的 RAG 仅检索公开问题；课程问题的 RAG 仅检索公开问题 + 同一课程的问题，不跨课程泄露私密问答；
   - `co.ai.enabled=false` 或 `CO_AI_API_KEY` 为空、或外部 HTTP 超时/5xx/格式异常时，仅记 `WARN` 日志（不打印密钥）并静默跳过，不影响学生提问主流程。

---

## 二、内置免费 AI 接入规范（智谱 BigModel GLM）

配置键固化在 `backend/co-bootstrap/src/main/resources/application.yml` 与 `deploy/.env*.example` / `deploy/docker-compose*.yml`：

| 配置项（`co.ai.*`） | 环境变量 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `co.ai.enabled` | `CO_AI_ENABLED` | `false` | 功能开关（CI 与无 Key 环境必须保持 `false`） |
| `co.ai.provider` | — | `zhipu-glm` | 默认内置提供方标识 |
| `co.ai.base-url` | `CO_AI_BASE_URL` | `https://open.bigmodel.cn/api/paas/v4` | OpenAI 兼容根地址（拼接 `/chat/completions`）；离线演示可切本地 Ollama `http://host.docker.internal:11434/v1` |
| `co.ai.api-key` | `CO_AI_API_KEY` | 空 | 智谱开放平台 API Key，**仅通过环境变量注入，严禁硬编码提交** |
| `co.ai.model` | `CO_AI_MODEL` | `glm-4-flash` | 智谱免费模型标识 |
| `co.ai.timeout-ms` | `CO_AI_TIMEOUT_MS` | `15000` | HTTP 连接与读取超时（毫秒） |
| `co.ai.max-tokens` | `CO_AI_MAX_TOKENS` | `800` | 单条参考回答最大生成 Token 数 |
| `co.ai.bot-username` | `CO_AI_BOT_USERNAME` | `ai_assistant` | 系统 AI 账号用户名 |
| `co.ai.rag-top-k` | `CO_AI_RAG_TOP_K` | `3` | 简易 RAG 检索相似校内问答条数上限 |

**HTTP 调用契约（Spring `RestClient` 原生实现，无额外重型 SDK）**：
- `POST {base-url}/chat/completions`
- Header：`Authorization: Bearer ${CO_AI_API_KEY}`、`Content-Type: application/json`
- Body：`{"model":"glm-4-flash","messages":[{"role":"system","content":...},{"role":"user","content":...}],"max_tokens":800,"temperature":0.4,"stream":false}`

---

## 三、模块归属与完成记录

| 负责人 | 负责模块与交付内容 | 状态 |
| --- | --- | --- |
| **刘俊琒** | PR #322（`dddb08e` / `2b9540c`）：`SystemAccounts`（`-100`）、`V202612100001` / `V202612100002` 迁移、`AnswerCommandService.submitAiAnswer`、`QA-1022` 禁采纳/认证、`co-reputation` 屏蔽与单测、前端基础 `aiGenerated` 类型与按钮禁用 | 已合入 `develop` |
| **魏志国** | 1. 规格定版与 `application.yml` / `deploy/` 的智谱 GLM 配置契约；<br>2. `co-bootstrap` 跨上下文模块：`AiProperties`、`AiConfig`、`AiChatClient`、`ZhipuGlmClient`、`QuestionPostedForAiEvent`、`AiAutoAnswerService`（课程隔离简易 RAG + 幂等防重 + 失败降级）、`AiAutoAnswerListener`；<br>3. 前端交互完善：`QuestionDetailPage.tsx` AI 回答专属卡片样式与「AI 参考回答 · 仅供参考」声明、新问题短窗口自动轻量轮询刷新及 Vitest 用例；<br>4. 后端单测 + 本地 Mock HTTP Server 集成测试（验证异步生成、RAG 上下文、超时/500 降级、幂等防重与声誉守恒） | 本分支实现与验证 |
