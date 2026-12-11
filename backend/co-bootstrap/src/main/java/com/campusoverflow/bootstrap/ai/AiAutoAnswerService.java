package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.discovery.domain.search.RelatedQuestionPolicy;
import com.campusoverflow.discovery.domain.search.SearchIndex;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.qa.api.event.QuestionPostedEvent;
import com.campusoverflow.qa.application.command.AnswerCommandService;
import com.campusoverflow.qa.application.port.QaReadModel;
import com.campusoverflow.qa.application.query.AnswerRow;
import com.campusoverflow.qa.domain.AnswerRepository;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.NotFoundException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * AI 自动回答编排服务（位于 co-bootstrap 装配层，符合 ArchUnit FF-2 / FF-4 边界）。
 *
 * <p>流程：开关/密钥检查 → 单题防重预检 → 课程信息与同可见范围校内相似问答（简易 RAG）组装
 * → 调用免费智谱 GLM → 校验长度并通过 {@link AnswerCommandService#submitAiAnswer} 落库。</p>
 */
@Service
public class AiAutoAnswerService {

    static final String SYSTEM_PROMPT = """
            你是校园技术问答平台 CampusOverflow 的「AI 助教」。
            请针对学生提出的课程或技术问题，给出清晰、准确、简洁的中文 Markdown 参考解答。
            要求：
            1. 优先分步骤解释原因与排查/解题思路，必要时附简短代码示例；
            2. 若提供了「校内相关历史问答参考」，可结合其中有效要点作答，但不要生硬照搬；
            3. 不确定的校内具体作业截止时间或私有规定请明确提示以任课教师通知为准，切勿编造；
            4. 篇幅尽量精炼（建议 150～500 字），直入主题。
            """;

    private static final Logger log = LoggerFactory.getLogger(AiAutoAnswerService.class);
    private static final int MIN_ANSWER_LEN = 10;
    private static final int MAX_ANSWER_LEN = 29500;
    private static final int MAX_QUESTION_EXCERPT = 1500;
    private static final int MAX_RAG_ANSWER_EXCERPT = 300;
    private static final int RAG_CANDIDATE_LIMIT = 20;

    private final AiProperties properties;
    private final AiChatClient chatClient;
    private final IdentityApi identity;
    private final SearchIndex searchIndex;
    private final QaReadModel qaReadModel;
    private final AnswerRepository answers;
    private final AnswerCommandService answerCommands;

    public AiAutoAnswerService(AiProperties properties, AiChatClient chatClient, IdentityApi identity,
                               SearchIndex searchIndex, QaReadModel qaReadModel, AnswerRepository answers,
                               AnswerCommandService answerCommands) {
        this.properties = properties;
        this.chatClient = chatClient;
        this.identity = identity;
        this.searchIndex = searchIndex;
        this.qaReadModel = qaReadModel;
        this.answers = answers;
        this.answerCommands = answerCommands;
    }

    /**
     * 为新发布的问题生成并落库一条 AI 参考回答。
     *
     * @return 成功落库的回答 ID；关闭、未配置、已存在、模型失败或问题已删时返回 {@link Optional#empty()}
     */
    public Optional<Long> generateAndSubmit(QuestionPostedEvent event) {
        if (event == null || !properties.isEnabled()) {
            return Optional.empty();
        }
        if (!properties.isReady()) {
            log.warn("co.ai.enabled=true 但未配置有效的 CO_AI_API_KEY / base-url / model，跳过问题 {} 的 AI 自动回答",
                    event.questionId());
            return Optional.empty();
        }
        // 调用大模型前先做单题防重预检，避免重复消耗免费 API 额度。
        if (answers.existsAiAnswer(event.questionId())) {
            log.debug("问题 {} 已有 AI 回答，跳过重复生成", event.questionId());
            return Optional.empty();
        }

        String userPrompt = buildUserPrompt(event);
        Optional<String> reply = chatClient.complete(SYSTEM_PROMPT, userPrompt);
        if (reply.isEmpty()) {
            return Optional.empty();
        }

        String body = sanitizeAnswerBody(reply.get());
        if (body == null) {
            log.warn("问题 {} 的 AI 返回内容过短（不足 {} 字），跳过落库", event.questionId(), MIN_ANSWER_LEN);
            return Optional.empty();
        }

        try {
            long answerId = answerCommands.submitAiAnswer(event.questionId(), body);
            log.info("已为问题 {} 生成 AI 参考回答（answerId={}, model={}）",
                    event.questionId(), answerId, properties.getModel());
            return Optional.of(answerId);
        } catch (NotFoundException | BusinessRuleException e) {
            // 例如：异步生成期间作者已删除该问题（QA-4001 / QA-1020），静默记录即可。
            log.warn("问题 {} 写入 AI 回答跳过：{}", event.questionId(), e.getMessage());
            return Optional.empty();
        } catch (Exception e) {
            log.warn("问题 {} 写入 AI 回答异常：{}", event.questionId(), e.getMessage());
            return Optional.empty();
        }
    }

    String buildUserPrompt(QuestionPostedEvent event) {
        StringBuilder sb = new StringBuilder();
        resolveCourseLabel(event.courseId()).ifPresent(label -> sb.append("所属课程：").append(label).append('\n'));
        if (event.tags() != null && !event.tags().isEmpty()) {
            sb.append("问题标签：").append(String.join("、", event.tags())).append('\n');
        }
        sb.append("问题标题：").append(event.title()).append('\n');
        sb.append("问题正文：\n").append(truncate(event.plainText(), MAX_QUESTION_EXCERPT)).append('\n');

        String ragContext = buildRagContext(event);
        if (!ragContext.isBlank()) {
            sb.append("\n校内相关历史问答参考（仅作辅助，请结合当前问题独立回答）：\n").append(ragContext);
        }
        return sb.toString();
    }

    private Optional<String> resolveCourseLabel(Long courseId) {
        if (courseId == null) {
            return Optional.empty();
        }
        try {
            return identity.findCourse(courseId)
                    .map(c -> c.code() + " " + c.name());
        } catch (Exception e) {
            log.debug("读取课程 {} 信息失败，降级忽略课程名：{}", courseId, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 简易校内 RAG：严格遵循课程可见范围——公开问题只查公开历史问答，课程问题只查公开 + 同课程历史问答，
     * 绝不跨课程检索私有问答，避免越权信息泄露。
     */
    private String buildRagContext(QuestionPostedEvent event) {
        int topK = properties.getRagTopK();
        if (topK <= 0 || event.tags() == null || event.tags().isEmpty()) {
            return "";
        }
        try {
            Set<Long> visibleCourses = event.courseId() == null ? Set.of() : Set.of(event.courseId());
            List<SearchIndex.RelatedCandidate> candidates = searchIndex.findCandidatesSharingTags(
                    event.questionId(), event.tags(), false, visibleCourses, RAG_CANDIDATE_LIMIT);
            if (candidates == null || candidates.isEmpty()) {
                return "";
            }
            List<SearchIndex.RelatedCandidate> ranked = RelatedQuestionPolicy.rank(
                    candidates, event.tags().size(), topK);
            StringBuilder rag = new StringBuilder();
            int idx = 1;
            for (SearchIndex.RelatedCandidate c : ranked) {
                Optional<AnswerRow> bestHumanAnswer = qaReadModel.findAnswers(c.questionId()).stream()
                        .filter(a -> !a.aiGenerated())
                        .max(Comparator.comparingInt(AnswerRow::score)
                                .thenComparing(a -> a.endorsedBy() != null));
                rag.append(idx++).append(". 历史问题《").append(c.title()).append("》");
                if (bestHumanAnswer.isPresent()) {
                    rag.append(" — 高赞人工回答摘要：")
                            .append(truncate(bestHumanAnswer.get().body(), MAX_RAG_ANSWER_EXCERPT));
                }
                rag.append('\n');
            }
            return rag.toString();
        } catch (Exception e) {
            log.debug("问题 {} 的校内 RAG 检索失败，降级为无上下文直答：{}", event.questionId(), e.getMessage());
            return "";
        }
    }

    static String sanitizeAnswerBody(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() < MIN_ANSWER_LEN) {
            return null;
        }
        if (trimmed.length() > MAX_ANSWER_LEN) {
            return trimmed.substring(0, MAX_ANSWER_LEN);
        }
        return trimmed;
    }

    private static String truncate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String single = text.replace('\r', ' ').trim();
        return single.length() <= maxLen ? single : single.substring(0, maxLen) + "…";
    }
}
