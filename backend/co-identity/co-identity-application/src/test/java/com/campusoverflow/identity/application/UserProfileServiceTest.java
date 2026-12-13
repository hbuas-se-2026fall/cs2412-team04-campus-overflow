package com.campusoverflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.identity.domain.Course;
import com.campusoverflow.identity.domain.CourseMember;
import com.campusoverflow.identity.domain.CourseRepository;
import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.domain.UnauthorizedException;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserProfileServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T03:00:00Z");

    private final FakeUsers users = new FakeUsers();
    private final CourseService courseService = new CourseService(new EmptyCourses(), users,
            Clock.fixed(NOW, ZoneOffset.UTC),
            (action, actorId, targetType, targetId, detail) -> { });
    private final UserProfileService service = new UserProfileService(users, courseService);

    private long studentId;

    @BeforeEach
    void setUp() {
        User u = users.save(User.register("2023001", "小明", "ming@campus.edu.cn", "hash",
                "计算机学院", "计科2301", NOW));
        studentId = u.id();
    }

    @Test
    void updatesCollegeAndClassNameAndPersists() {
        Actor actor = new Actor(studentId, "小明", Role.STUDENT);
        MeView view = service.update(actor, "  软件学院  ", " 软工2302 ");

        assertThat(view.college()).isEqualTo("软件学院");
        assertThat(view.className()).isEqualTo("软工2302");
        User reloaded = users.findById(studentId).orElseThrow();
        assertThat(reloaded.college()).isEqualTo("软件学院");
        assertThat(reloaded.className()).isEqualTo("软工2302");
    }

    @Test
    void rejectsTooLongFieldWithUnifiedErrorCode() {
        Actor actor = new Actor(studentId, "小明", Role.STUDENT);
        String over = "学".repeat(51);
        assertThatThrownBy(() -> service.update(actor, over, "计科2301"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo("ID-1008");
    }

    @Test
    void rejectsDisabledOrMissingOrAnonymousUser() {
        assertThatThrownBy(() -> service.update(null, "软件学院", "软工2302"))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.update(new Actor(999L, "ghost", Role.STUDENT), "软件学院", "软工2302"))
                .isInstanceOf(NotFoundException.class);

        User u = users.findById(studentId).orElseThrow();
        u.disable(new Actor(100L, "admin", Role.ADMIN));
        users.save(u);
        assertThatThrownBy(() -> service.update(new Actor(studentId, "小明", Role.STUDENT), "软件学院", "软工2302"))
                .isInstanceOf(UnauthorizedException.class);
    }

    private static final class FakeUsers implements UserRepository {
        private final Map<Long, User> byId = new HashMap<>();
        private final AtomicLong seq = new AtomicLong(1);

        @Override public Optional<User> findById(long id) { return Optional.ofNullable(byId.get(id)); }
        @Override public Optional<User> findByUsername(String username) { return Optional.empty(); }
        @Override public Optional<User> findByDisplayName(String displayName) { return Optional.empty(); }
        @Override public boolean existsByUsername(String username) { return false; }
        @Override public boolean existsByDisplayName(String displayName) { return false; }
        @Override public boolean existsByEmail(String email) { return false; }
        @Override public List<User> findAllById(Collection<Long> ids) { return List.of(); }
        @Override public PageResult<User> findByVerified(boolean verified, PageRequest page) {
            return new PageResult<>(List.of(), 0, page.page(), page.size());
        }

        @Override
        public User save(User user) {
            if (user.id() == null) {
                user.assignId(seq.getAndIncrement());
            }
            byId.put(user.id(), user);
            return user;
        }
    }

    private static final class EmptyCourses implements CourseRepository {
        @Override public Course save(Course course) { return course; }
        @Override public void updateTeacher(long courseId, long teacherId) { }
        @Override public Optional<Course> findById(long id) { return Optional.empty(); }
        @Override public List<Course> findAll() { return List.of(); }
        @Override public boolean existsByCodeAndTerm(String code, String term) { return false; }
        @Override public Optional<CourseMember> findMember(long courseId, long userId) { return Optional.empty(); }
        @Override public CourseMember saveMember(CourseMember member) { return member; }
        @Override public void deleteMember(long courseId, long userId) { }
        @Override public List<CourseMember> findMembers(long courseId) { return List.of(); }
        @Override public List<CourseMember> findMembershipsOfUser(long userId) { return List.of(); }
    }
}
