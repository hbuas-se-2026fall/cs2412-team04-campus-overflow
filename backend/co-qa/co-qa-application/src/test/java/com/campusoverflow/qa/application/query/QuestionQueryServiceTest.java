package com.campusoverflow.qa.application.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.qa.application.fake.QaTestFixtures.CountingViewCounter;
import com.campusoverflow.qa.application.fake.QaTestFixtures.InMemoryListCache;
import com.campusoverflow.qa.application.fake.QaTestFixtures.InMemoryReadModel;
import com.campusoverflow.qa.application.fake.QaTestFixtures.StubIdentity;
import com.campusoverflow.qa.application.fake.QaTestFixtures.StubRenderer;
import com.campusoverflow.qa.application.port.QuestionListCache;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * T1-10 验收：list 命中缓存不再回源、detail 的“我的投票”按 QUESTION:id / ANSWER:id 取值、
 * popularTags 的 limit 夹在 1–50。
 */
class QuestionQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-10-08T06:00:00Z");
    private static final Long COURSE_ID = 100L;
    private static final PageRequest PAGE = new PageRequest(1, 20);

    private final InMemoryReadModel readModel = new InMemoryReadModel();
    private final InMemoryListCache cache = new InMemoryListCache();
    private final CountingViewCounter viewCounter = new CountingViewCounter();
    private final StubIdentity identity = new StubIdentity()
            .withUser(1, "小明", Role.STUDENT)
            .withUser(2, "小红", Role.STUDENT)
            .withUser(9, "王老师", Role.TEACHER)
            .withCourseMember(1, COURSE_ID)
            .withCourseMember(2, COURSE_ID);

    private final Actor ming = new Actor(1, "小明", Role.STUDENT);

    private QuestionQueryService service;

    @BeforeEach
    void setUp() {
        service = new QuestionQueryService(readModel, identity, new StubRenderer(), viewCounter, cache);
    }

    private static QuestionRow questionRow(long id, long authorId, String title, String body, Long acceptedAnswerId) {
        return new QuestionRow(id, authorId, COURSE_ID, title, body, List.of("java", "红黑树"), acceptedAnswerId, 5, 2,
                30, NOW, NOW);
    }

    private static QuestionRow publicQuestionRow(long id, long authorId, String title, String body) {
        return new QuestionRow(id, authorId, null, title, body, List.of("java"), null, 5, 2, 30, NOW, NOW);
    }

    @Test
    @DisplayName("列表：第一次回源并回填缓存，第二次直接命中缓存")
    void listUsesCacheAside() {
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？希望有直观解释。", null));

        PageResult<QuestionSummaryView> first = service.list(COURSE_ID, PAGE, ming);
        PageResult<QuestionSummaryView> second = service.list(COURSE_ID, PAGE, ming);

        assertThat(first.items()).hasSize(1);
        assertThat(second.items()).hasSize(1);
        assertThat(readModel.listCalls).hasSize(1);   // 第二次没有再查库
        assertThat(cache.misses).isEqualTo(1);
        assertThat(cache.hits).isEqualTo(1);
    }

    @Test
    @DisplayName("列表：回填缓存必须使用读取时的代际号，避免旧快照写进新代")
    void listWritesBackWithGenerationSeenAtRead() {
        AtomicLong putGeneration = new AtomicLong(-1);
        QuestionListCache fixedGenerationCache = new QuestionListCache() {
            @Override
            public Lookup get(Long courseId, Long viewerId, PageRequest page, String scope) {
                return new Lookup(7L, Optional.empty());
            }

            @Override
            public void put(Long courseId, Long viewerId, PageRequest page, String scope, long generation,
                            PageResult<QuestionSummaryView> value) {
                putGeneration.set(generation);
            }

            @Override
            public void invalidateAll() {
            }
        };
        QuestionQueryService serviceWithFixedCache = new QuestionQueryService(readModel, identity,
                new StubRenderer(), viewCounter, fixedGenerationCache);
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", null));

        serviceWithFixedCache.list(null, PAGE, ming);

        assertThat(putGeneration).hasValue(7L);
    }

    @Test
    @DisplayName("列表：作者信息批量回填，摘要截断到 160 字，有采纳回答时 accepted 为真")
    void listMapsAuthorExcerptAndAcceptedFlag() {
        String longBody = "变色为什么不够？".repeat(60);
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", longBody, 50L));
        readModel.answers.add(new AnswerRow(50L, 2L, "关键看叔叔节点的颜色。", 8, null, NOW, NOW));
        readModel.questions.add(questionRow(13L, 404L, "作者已经注销的老问题标题", "这条问题的作者在用户表里查不到。",
                null));

        PageResult<QuestionSummaryView> page = service.list(COURSE_ID, PAGE, ming);

        QuestionSummaryView first = page.items().get(0);
        assertThat(first.author().displayName()).isEqualTo("小明");
        assertThat(first.excerpt()).hasSize(160);
        assertThat(first.accepted()).isTrue();
        assertThat(first.tags()).containsExactly("java", "红黑树");

        QuestionSummaryView orphan = page.items().get(1);
        assertThat(orphan.author().displayName()).isEqualTo("已注销用户");
        assertThat(orphan.accepted()).isFalse();
    }

    @Test
    @DisplayName("详情：我的投票按 QUESTION:id 与 ANSWER:id 取值，评论挂到各自宿主，浏览数 +1")
    void detailAssemblesVotesCommentsAndPermissions() {
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", 50L));
        readModel.answers.add(new AnswerRow(50L, 2L, "关键看叔叔节点的颜色。", 8, 9L, NOW, NOW));
        readModel.answers.add(new AnswerRow(51L, 2L, "补充一个反例更直观。", 3, null, NOW.plusSeconds(60), NOW));
        readModel.comments.add(new CommentRow(70L, "QUESTION", 12L, 2L, null, "同问", NOW));
        readModel.comments.add(new CommentRow(71L, "ANSWER", 50L, 1L, null, "懂了，谢谢", NOW));
        readModel.myVotes.put("QUESTION:12", 1);
        readModel.myVotes.put("ANSWER:50", -1);

        QuestionDetailView detail = service.detail(12L, ming, true);

        assertThat(detail.myVote()).isEqualTo(1);
        assertThat(detail.permissions().canEdit()).isTrue();
        assertThat(detail.permissions().canAccept()).isFalse();     // 已经采纳过，不能再采纳
        assertThat(detail.bodyHtml()).isEqualTo("<p>变色为什么不够？</p>");
        assertThat(detail.course().code()).isEqualTo("CS2001");

        // 已采纳的回答排在最前，且 vote 取自 ANSWER:50
        AnswerView accepted = detail.answers().get(0);
        assertThat(accepted.id()).isEqualTo(50L);
        assertThat(accepted.accepted()).isTrue();
        assertThat(accepted.myVote()).isEqualTo(-1);
        assertThat(accepted.endorsedBy().displayName()).isEqualTo("王老师");
        assertThat(accepted.comments()).extracting(CommentView::body).containsExactly("懂了，谢谢");
        assertThat(accepted.canEdit()).isFalse();                  // 小红写的，小明不能改

        assertThat(detail.answers().get(1).myVote()).isZero();     // 没有投票记录
        assertThat(detail.comments()).extracting(CommentView::body).containsExactly("同问");

        assertThat(viewCounter.incremented).containsExactly(12L);
        assertThat(readModel.voteLookups).hasSize(1);
    }

    @Test
    @DisplayName("详情：历史脏数据——accepted_answer_id 指向已删回答时无幽灵采纳标记，且可重新采纳")
    void detailToleratesStaleAcceptedAnswerId() {
        // 问题仍记着采纳 50，但 50 已被删除（读模型 deleted_at IS NULL 过滤后不在列表里），
        // 只剩一条普通回答 51。这是写入侧修复前留下的历史脏数据。
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", 50L));
        readModel.answers.add(new AnswerRow(51L, 2L, "补充一个反例更直观。", 3, null, NOW, NOW));

        QuestionDetailView detail = service.detail(12L, ming, true);

        // 幽灵标记清除：详情不带采纳 ID，回答也不显示已采纳
        assertThat(detail.acceptedAnswerId()).isNull();
        assertThat(detail.answers()).allSatisfy(answer -> assertThat(answer.accepted()).isFalse());
        // 提问者（ming 是作者）重新获得采纳权限
        assertThat(detail.permissions().canAccept()).isTrue();
    }

    @Test
    @DisplayName("列表：历史脏数据——accepted_answer_id 指向已删回答时不显示已采纳")
    void listToleratesStaleAcceptedAnswerId() {
        // 采纳 50 但 50 已被删除，只剩普通回答 51：列表摘要不应再显示“已采纳”。
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", 50L));
        readModel.answers.add(new AnswerRow(51L, 2L, "补充一个反例更直观。", 3, null, NOW, NOW));

        PageResult<QuestionSummaryView> page = service.list(COURSE_ID, PAGE, ming);

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).accepted()).isFalse();
    }

    @Test
    @DisplayName("详情：正常采纳不受容错影响——采纳 ID 指向可见回答时仍标记已采纳、不可再采纳")
    void detailKeepsValidAcceptedAnswer() {
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", 50L));
        readModel.answers.add(new AnswerRow(50L, 2L, "关键看叔叔节点的颜色。", 8, null, NOW, NOW));

        QuestionDetailView detail = service.detail(12L, ming, true);

        assertThat(detail.acceptedAnswerId()).isEqualTo(50L);
        assertThat(detail.answers().get(0).accepted()).isTrue();
        assertThat(detail.permissions().canAccept()).isFalse();
    }

    @Test
    @DisplayName("列表：未登录只看到公开问题，成员能看到自己课程的问题")
    void listRespectsCourseVisibility() {
        readModel.questions.add(publicQuestionRow(11L, 1L, "公开问题", "所有用户都能看到这条公开问题。"));
        readModel.questions.add(questionRow(12L, 1L, "课程问题", "只有课程成员能看到这条课程问题。", null));

        PageResult<QuestionSummaryView> anonymous = service.list(null, PAGE, null);
        PageResult<QuestionSummaryView> member = service.list(null, PAGE, ming);
        Actor outsider = new Actor(3, "路人", Role.STUDENT);
        PageResult<QuestionSummaryView> outsiderPage = service.list(null, PAGE, outsider);

        assertThat(anonymous.items()).extracting(QuestionSummaryView::id).containsExactly(11L);
        assertThat(member.items()).extracting(QuestionSummaryView::id).containsExactly(11L, 12L);
        assertThat(outsiderPage.items()).extracting(QuestionSummaryView::id).containsExactly(11L);
    }

    @Test
    @DisplayName("列表：非成员显式筛选课程时返回 403")
    void listRejectsNonMemberCourseFilter() {
        Actor outsider = new Actor(3, "路人", Role.STUDENT);

        assertThatThrownBy(() -> service.list(COURSE_ID, PAGE, outsider))
                .isInstanceOf(com.campusoverflow.shared.domain.ForbiddenException.class);
    }

    @Test
    @DisplayName("详情：未登录时只能看公开问题，不查投票、权限全为 false")
    void detailForAnonymous() {
        readModel.questions.add(publicQuestionRow(12L, 1L, "没有关联课程的公开问题标题", "公开问题对所有用户可见。"));

        QuestionDetailView detail = service.detail(12L, null, true);

        assertThat(detail.myVote()).isZero();
        assertThat(detail.permissions()).isEqualTo(PermissionsView.NONE);
        assertThat(readModel.voteLookups).isEmpty();
    }

    @Test
    @DisplayName("详情：未登录不能查看课程内问题")
    void anonymousCannotViewCourseQuestion() {
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", null));

        assertThatThrownBy(() -> service.detail(12L, null, true))
                .isInstanceOf(com.campusoverflow.shared.domain.ForbiddenException.class);
    }

    @Test
    @DisplayName("详情：未加入课程的学生不能查看课程内问题")
    void nonMemberCannotViewCourseQuestion() {
        readModel.questions.add(questionRow(12L, 1L, "红黑树插入后为什么必须旋转？", "变色为什么不够？", null));
        Actor outsider = new Actor(3, "路人", Role.STUDENT);

        assertThatThrownBy(() -> service.detail(12L, outsider, true))
                .isInstanceOf(com.campusoverflow.shared.domain.ForbiddenException.class);
    }

    @Test
    @DisplayName("详情：问题不存在或已删除时返回 404")
    void detailOfMissingQuestionIsNotFound() {
        assertThatThrownBy(() -> service.detail(999L, ming, true)).isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("热门标签：limit 被夹在 1–50，并按 viewer 课程范围过滤")
    void popularTagsClampsLimitAndScopesToViewer() {
        readModel.tags.addAll(List.of(new TagView("java", 30), new TagView("红黑树", 20), new TagView("mysql", 10)));

        assertThat(service.popularTags(0, ming)).hasSize(1);      // 0 → 1
        assertThat(service.popularTags(-5, ming)).hasSize(1);     // 负数 → 1
        assertThat(service.popularTags(100, ming)).hasSize(3);    // 100 → 50，但只有 3 条
        assertThat(readModel.tagScopes).contains("false:[100]");

        service.popularTags(20, null);
        assertThat(readModel.tagScopes).contains("false:[]");
    }
}
