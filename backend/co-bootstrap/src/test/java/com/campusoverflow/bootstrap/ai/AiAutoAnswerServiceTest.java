package com.campusoverflow.bootstrap.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.campusoverflow.discovery.domain.search.SearchIndex;
import com.campusoverflow.identity.api.CourseSummary;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.qa.api.event.QuestionPostedEvent;
import com.campusoverflow.qa.application.command.AnswerCommandService;
import com.campusoverflow.qa.application.port.QaReadModel;
import com.campusoverflow.qa.application.query.AnswerRow;
import com.campusoverflow.qa.domain.AnswerRepository;
import com.campusoverflow.shared.domain.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AiAutoAnswerServiceTest {

    private AiProperties properties;
    private AiChatClient chatClient;
    private IdentityApi identity;
    private SearchIndex searchIndex;
    private QaReadModel qaReadModel;
    private AnswerRepository answers;
    private AnswerCommandService answerCommands;
    private AiAutoAnswerService service;

    @BeforeEach
    void setUp() {
        properties = new AiProperties();
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        properties.setModel("glm-4-flash");
        chatClient = mock(AiChatClient.class);
        identity = mock(IdentityApi.class);
        searchIndex = mock(SearchIndex.class);
        qaReadModel = mock(QaReadModel.class);
        answers = mock(AnswerRepository.class);
        answerCommands = mock(AnswerCommandService.class);
        service = new AiAutoAnswerService(properties, chatClient, identity, searchIndex,
                qaReadModel, answers, answerCommands);
    }

    @Test
    void skipsWhenDisabledOrAlreadyHasAiAnswer() {
        QuestionPostedEvent event = sampleEvent(10L, 1L);

        properties.setEnabled(false);
        assertThat(service.generateAndSubmit(event)).isEmpty();
        verifyNoInteractions(chatClient, answerCommands);

        properties.setEnabled(true);
        when(answers.existsAiAnswer(10L)).thenReturn(true);
        assertThat(service.generateAndSubmit(event)).isEmpty();
        verifyNoInteractions(chatClient, answerCommands);
    }

    @Test
    void buildsCourseScopedRagPromptExcludingAiAnswersAndSubmitsAiAnswer() {
        QuestionPostedEvent event = sampleEvent(20L, 5L);
        when(answers.existsAiAnswer(20L)).thenReturn(false);
        when(identity.findCourse(5L)).thenReturn(Optional.of(new CourseSummary(5L, "CS2001", "数据结构", "2026秋", 10L)));
        when(searchIndex.findCandidatesSharingTags(eq(20L), eq(List.of("java", "tree")), eq(false), eq(Set.of(5L)), anyInt()))
                .thenReturn(List.of(new SearchIndex.RelatedCandidate(11L, "红黑树左旋如何维护父指针", 5L, 2, 2, 5, 2, true)));
        Instant now = Instant.parse("2026-12-10T01:00:00Z");
        when(qaReadModel.findAnswers(11L)).thenReturn(List.of(
                new AnswerRow(101L, -100L, "旧AI回答不应作为RAG人工参考", 99, null, now, now, true),
                new AnswerRow(102L, 2L, "左旋时先挂右子树的左孩子，再更新 parent 指针。", 8, null, now, now, false)
        ));
        when(chatClient.complete(anyString(), anyString()))
                .thenReturn(Optional.of("建议按三步排查红黑树插入后的旋转逻辑，特别注意根结点着色。"));
        when(answerCommands.submitAiAnswer(eq(20L), anyString())).thenReturn(888L);

        Optional<Long> id = service.generateAndSubmit(event);

        assertThat(id).contains(888L);
        ArgumentCaptor<String> promptCap = ArgumentCaptor.forClass(String.class);
        verify(chatClient).complete(eq(AiAutoAnswerService.SYSTEM_PROMPT), promptCap.capture());
        assertThat(promptCap.getValue())
                .contains("CS2001 数据结构")
                .contains("红黑树左旋如何维护父指针")
                .contains("左旋时先挂右子树的左孩子")
                .doesNotContain("旧AI回答不应作为RAG人工参考");
        verify(answerCommands).submitAiAnswer(20L, "建议按三步排查红黑树插入后的旋转逻辑，特别注意根结点着色。");
    }

    @Test
    void publicQuestionUsesPublicOnlyRagVisibility() {
        QuestionPostedEvent event = sampleEvent(21L, null);
        when(answers.existsAiAnswer(21L)).thenReturn(false);
        when(searchIndex.findCandidatesSharingTags(eq(21L), any(), eq(false), eq(Set.of()), anyInt()))
                .thenReturn(List.of());
        when(chatClient.complete(anyString(), anyString()))
                .thenReturn(Optional.of("这里给出至少十个字的公开问题参考解答步骤。"));
        when(answerCommands.submitAiAnswer(eq(21L), anyString())).thenReturn(889L);

        assertThat(service.generateAndSubmit(event)).contains(889L);
        verify(searchIndex).findCandidatesSharingTags(eq(21L), eq(List.of("java", "tree")), eq(false), eq(Set.of()), anyInt());
    }

    @Test
    void skipsTooShortReplyAndHandlesDeletedQuestionGracefully() {
        QuestionPostedEvent event = sampleEvent(30L, null);
        when(answers.existsAiAnswer(30L)).thenReturn(false);
        when(searchIndex.findCandidatesSharingTags(anyLong(), any(), eq(false), any(), anyInt())).thenReturn(List.of());

        when(chatClient.complete(anyString(), anyString())).thenReturn(Optional.of("太短了"));
        assertThat(service.generateAndSubmit(event)).isEmpty();
        verify(answerCommands, never()).submitAiAnswer(anyLong(), anyString());

        when(chatClient.complete(anyString(), anyString()))
                .thenReturn(Optional.of("这是一段足够长度的参考解答，但在写入前问题被删了。"));
        when(answerCommands.submitAiAnswer(eq(30L), anyString()))
                .thenThrow(new NotFoundException("QA-4001", "问题不存在或已删除"));
        assertThat(service.generateAndSubmit(event)).isEmpty();
    }

    private static QuestionPostedEvent sampleEvent(long questionId, Long courseId) {
        return new QuestionPostedEvent(
                "evt-" + questionId,
                Instant.parse("2026-12-10T02:00:00Z"),
                questionId,
                7L,
                courseId,
                "红黑树插入后为什么出现双红冲突",
                "我在实现红黑树插入修复时，叔叔结点为黑色场景左旋后根节点颜色不对。",
                List.of("java", "tree")
        );
    }
}
