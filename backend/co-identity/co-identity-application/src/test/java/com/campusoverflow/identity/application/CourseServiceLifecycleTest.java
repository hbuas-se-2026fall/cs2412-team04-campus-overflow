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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 课程成员生命周期：退出课程/移除成员（Q-73 闭环，2026-11-29）。 */
class CourseServiceLifecycleTest {

    private static final long ADMIN_ID = 3L;
    private static final long CREATOR_ID = 2L;
    private static final long STUDENT_ID = 6L;
    private static final long NEW_TEACHER_ID = 9L;
    private static final long COURSE_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    private CourseRepository courses;
    private com.campusoverflow.identity.domain.UserRepository users;
    private CourseService service;
    private final Actor admin = new Actor(ADMIN_ID, "管理员", Role.ADMIN);
    private final Actor student = new Actor(STUDENT_ID, "小刚", Role.STUDENT);
    private Course course;

    @BeforeEach
    void setUp() {
        courses = mock(CourseRepository.class);
        users = mock(com.campusoverflow.identity.domain.UserRepository.class);
        service = new CourseService(courses, users,
                Clock.fixed(NOW, ZoneOffset.UTC));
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
    @DisplayName("ADMIN 经 assignRole 设 TEACHER：原教师降 TA、新教师升 TEACHER，随后可移除原教师")
    void adminSetTeacherThenRemoveOldTeacher() {
        CourseMember oldRow = CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW);
        CourseMember newRow = CourseMember.student(COURSE_ID, NEW_TEACHER_ID, NOW);
        when(courses.findMember(COURSE_ID, CREATOR_ID)).thenReturn(Optional.of(oldRow));
        when(courses.findMember(COURSE_ID, NEW_TEACHER_ID)).thenReturn(Optional.of(newRow));
        when(users.findById(NEW_TEACHER_ID)).thenReturn(Optional.of(
                com.campusoverflow.identity.domain.User.reconstitute(NEW_TEACHER_ID, "u9", "新教师", "u9@c.cn",
                        "h", Role.TEACHER, com.campusoverflow.identity.domain.UserStatus.ACTIVE, true,
                        null, null, NOW, 0)));

        service.assignRole(admin, COURSE_ID, NEW_TEACHER_ID, CourseRole.TEACHER);

        assertThat(course.teacherId()).isEqualTo(NEW_TEACHER_ID);
        assertThat(oldRow.role()).isEqualTo(CourseRole.TA);
        assertThat(newRow.role()).isEqualTo(CourseRole.TEACHER);
        verify(courses).save(course);
        verify(courses).saveMember(oldRow);
        verify(courses).saveMember(newRow);

        // 改派后原教师已是 TA，不再受 ID-1015 保护，可以移除。
        service.removeMember(admin, COURSE_ID, CREATOR_ID);
        verify(courses).deleteMember(COURSE_ID, CREATOR_ID);
    }

    @Test
    @DisplayName("ADMIN 先改派（降 TEACHER 行为 STUDENT）后即可移除")
    void adminDemoteThenRemoveFlow() {
        memberRow(8L, CourseRole.TEACHER);
        Actor demoted = new Actor(8L, "被降级教师", Role.STUDENT);
        when(users.findById(8L)).thenReturn(Optional.of(
                com.campusoverflow.identity.domain.User.reconstitute(8L, "u8", "被降级教师", "u8@c.cn",
                        "h", Role.STUDENT, com.campusoverflow.identity.domain.UserStatus.ACTIVE, true,
                        null, null, NOW, 0)));
        when(courses.findMember(COURSE_ID, 8L)).thenReturn(Optional.of(
                CourseMember.reconstitute(COURSE_ID, 8L, CourseRole.STUDENT, NOW)));

        // assignRole（ADMIN 通道降级课程角色）
        service.assignRole(admin, COURSE_ID, 8L, CourseRole.STUDENT);
        // 再移除
        service.removeMember(admin, COURSE_ID, 8L);

        verify(courses).deleteMember(COURSE_ID, 8L);
        assertThat(courses.findMember(COURSE_ID, 8L).orElseThrow().role()).isEqualTo(CourseRole.STUDENT);
    }
}
