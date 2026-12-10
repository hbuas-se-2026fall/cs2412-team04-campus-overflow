package com.campusoverflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.campusoverflow.identity.domain.Course;
import com.campusoverflow.identity.domain.CourseMember;
import com.campusoverflow.identity.domain.CourseRepository;
import com.campusoverflow.identity.domain.CourseRole;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 课程成员生命周期：退出课程/移除成员（Q-73 闭环，2026-11-29）。 */
class CourseServiceLifecycleTest {

    private static final long ADMIN_ID = 3L;
    private static final long CREATOR_ID = 2L;
    private static final long STUDENT_ID = 6L;
    private static final long COURSE_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    private CourseRepository courses;
    private com.campusoverflow.identity.domain.UserRepository users;
    private CourseService service;
    private final List<String> audits = new ArrayList<>();
    private final Actor admin = new Actor(ADMIN_ID, "管理员", Role.ADMIN);
    private final Actor student = new Actor(STUDENT_ID, "小刚", Role.STUDENT);
    private Course course;

    @BeforeEach
    void setUp() {
        courses = mock(CourseRepository.class);
        users = mock(com.campusoverflow.identity.domain.UserRepository.class);
        service = new CourseService(courses, users,
                Clock.fixed(NOW, ZoneOffset.UTC),
                (action, actorId, targetType, targetId, detail) -> audits.add(action));
        course = com.campusoverflow.identity.domain.Course.reconstitute(COURSE_ID, "CS2001", "数据结构",
                "2026-秋", CREATOR_ID, NOW);
        when(courses.findById(COURSE_ID)).thenReturn(Optional.of(course));
    }

    private void memberRow(long userId, CourseRole role) {
        when(courses.findMember(COURSE_ID, userId))
                .thenReturn(Optional.of(CourseMember.reconstitute(COURSE_ID, userId, role, NOW)));
    }

    @Test
    @DisplayName("学生自退课程：成员行删除")
    void studentLeavesOwnCourse() {
        memberRow(STUDENT_ID, CourseRole.STUDENT);

        service.removeMember(student, COURSE_ID, STUDENT_ID);

        verify(courses).deleteMember(COURSE_ID, STUDENT_ID);
        assertThat(audits).contains("COURSE_MEMBER_REMOVED");
    }

    @Test
    @DisplayName("课程教师自退：拒绝 ID-1015（课程不能无主）")
    void courseTeacherCannotLeaveOwnCourse() {
        memberRow(CREATOR_ID, CourseRole.TEACHER);
        Actor creatorDemoted = new Actor(CREATOR_ID, "原教师", Role.STUDENT);

        assertThatThrownBy(() -> service.removeMember(creatorDemoted, COURSE_ID, CREATOR_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("课程教师不能退出");
    }

    @Test
    @DisplayName("课程 TEACHER 行被任何人（含 ADMIN）移除：拒绝 ID-1015，须先改派")
    void teacherRowCannotBeRemovedEvenByAdmin() {
        memberRow(CREATOR_ID, CourseRole.TEACHER);

        assertThatThrownBy(() -> service.removeMember(admin, COURSE_ID, CREATOR_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("先由管理员改派");
    }

    @Test
    @DisplayName("ADMIN 移除学生成员：放行")
    void adminRemovesStudentMember() {
        memberRow(STUDENT_ID, CourseRole.STUDENT);

        service.removeMember(admin, COURSE_ID, STUDENT_ID);

        verify(courses).deleteMember(COURSE_ID, STUDENT_ID);
    }

    @Test
    @DisplayName("课程教师移除学生成员：放行")
    void courseTeacherRemovesStudentMember() {
        memberRow(CREATOR_ID, CourseRole.TEACHER);
        memberRow(STUDENT_ID, CourseRole.STUDENT);
        Actor teacher = new Actor(CREATOR_ID, "王老师", Role.TEACHER);

        service.removeMember(teacher, COURSE_ID, STUDENT_ID);

        verify(courses).deleteMember(COURSE_ID, STUDENT_ID);
    }

    @Test
    @DisplayName("课程教师（全局 TA）移除学生成员：放行（改派后的 TA 课程教师）")
    void globalTaCourseTeacherRemovesStudentMember() {
        course = Course.reconstitute(COURSE_ID, "CS2001", "数据结构", "2026-秋", STUDENT_ID, NOW);
        when(courses.findById(COURSE_ID)).thenReturn(Optional.of(course));
        memberRow(STUDENT_ID, CourseRole.TEACHER);
        memberRow(8L, CourseRole.STUDENT);
        Actor taTeacher = new Actor(STUDENT_ID, "李老师", Role.TA);

        service.removeMember(taTeacher, COURSE_ID, 8L);

        verify(courses).deleteMember(COURSE_ID, 8L);
    }

    @Test
    @DisplayName("无关学生移除他人：403 ID-3003")
    void unrelatedStudentCannotRemoveOthers() {
        memberRow(STUDENT_ID, CourseRole.STUDENT);
        Actor unrelated = new Actor(99L, "路人", Role.STUDENT);

        assertThatThrownBy(() -> service.removeMember(unrelated, COURSE_ID, STUDENT_ID))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("只有课程教师或管理员");
    }

    @Test
    @DisplayName("非成员：404 ID-4003")
    void removingNonMemberReturns404() {
        when(courses.findMember(anyLong(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.removeMember(admin, COURSE_ID, 123L))
                .isInstanceOf(com.campusoverflow.shared.domain.NotFoundException.class)
                .hasMessageContaining("不是课程成员");
    }

    @Test
    @DisplayName("降级后的原教师（全局 STUDENT + 课程 TEACHER 行）自退：仍拒绝，须先改派")
    void demotedTeacherRowStillProtected() {
        // Q-72 之后全局降级不改成员行；TEACHER 行保护与全局角色无关（Q-73 生命周期口径）
        memberRow(8L, CourseRole.TEACHER);
        Actor demoted = new Actor(8L, "被降级教师", Role.STUDENT);

        assertThatThrownBy(() -> service.removeMember(demoted, COURSE_ID, 8L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("课程教师不能退出");
    }

    @Test
    @DisplayName("ADMIN 先任命新教师（旧教师自动降级）后即可移除旧教师")
    void adminTransferThenRemoveOldTeacherFlow() {
        when(courses.findById(COURSE_ID)).thenReturn(Optional.of(Course.reconstitute(
                COURSE_ID, "CS2001", "数据结构", "2026-秋", 8L, NOW)));
        memberRow(8L, CourseRole.TEACHER);
        memberRow(6L, CourseRole.STUDENT);
        when(users.findById(8L)).thenReturn(Optional.of(
                com.campusoverflow.identity.domain.User.reconstitute(8L, "u8", "被降级教师", "u8@c.cn",
                        "h", Role.STUDENT, com.campusoverflow.identity.domain.UserStatus.ACTIVE, true,
                        null, null, NOW, 0)));
        when(users.findById(6L)).thenReturn(Optional.of(
                com.campusoverflow.identity.domain.User.reconstitute(6L, "u6", "新教师", "u6@c.cn",
                        "h", Role.TEACHER, com.campusoverflow.identity.domain.UserStatus.ACTIVE, true,
                        null, null, NOW, 0)));

        // 管理员把 6 号任命为新教师：旧教师 8 号自动降为 STUDENT，teacherId 同步到 6
        service.assignRole(admin, COURSE_ID, 6L, CourseRole.TEACHER);
        assertThat(courses.findById(COURSE_ID).orElseThrow().teacherId()).isEqualTo(6L);
        assertThat(courses.findMember(COURSE_ID, 8L).orElseThrow().role()).isEqualTo(CourseRole.STUDENT);

        // 旧教师已不是 TEACHER 行，ADMIN 可以移除
        service.removeMember(admin, COURSE_ID, 8L);

        verify(courses).deleteMember(COURSE_ID, 8L);
    }
}
