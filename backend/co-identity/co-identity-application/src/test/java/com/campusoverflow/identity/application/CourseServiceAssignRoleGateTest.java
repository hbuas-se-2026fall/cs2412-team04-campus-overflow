package com.campusoverflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.campusoverflow.identity.domain.Course;
import com.campusoverflow.identity.domain.CourseMember;
import com.campusoverflow.identity.domain.CourseRepository;
import com.campusoverflow.identity.domain.CourseRole;
import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.identity.domain.UserStatus;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** assignRole 的授权与课程角色语义（越权修复 + Q-73 改派闭环，2026-11-29）。 */
class CourseServiceAssignRoleGateTest {

    private static final long ADMIN_ID = 3L;
    private static final long CREATOR_ID = 2L;
    private static final long TARGET_ID = 6L;
    private static final long NEW_TEACHER_ID = 9L;
    private static final long COURSE_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    private UserRepository users;
    private CourseRepository courses;
    private CourseService service;
    private final Actor admin = new Actor(ADMIN_ID, "管理员", Role.ADMIN);

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        courses = mock(CourseRepository.class);
        service = new CourseService(courses, users, Clock.fixed(NOW, ZoneOffset.UTC));

        Course course = Course.reconstitute(COURSE_ID, "CS2001", "数据结构", "2026-秋", CREATOR_ID, NOW);
        when(courses.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(users.findById(CREATOR_ID)).thenReturn(Optional.of(user(CREATOR_ID, Role.TEACHER)));
        when(users.findById(TARGET_ID)).thenReturn(Optional.of(user(TARGET_ID, Role.STUDENT)));
    }

    private static User user(long id, Role role) {
        return User.reconstitute(id, "u" + id, "用户" + id, "u" + id + "@campus.edu", "h", role,
                UserStatus.ACTIVE, true, null, null, NOW, 0);
    }

    @Test
    @DisplayName("被降级的创建人（全局 STUDENT）：失去任命权（越权回归）")
    void demotedCreatorCannotAssignRole() {
        Actor demotedCreator = new Actor(CREATOR_ID, "原教师", Role.STUDENT);
        assertThatThrownBy(() -> service.assignRole(demotedCreator, COURSE_ID, TARGET_ID, CourseRole.TA))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("只有课程教师或管理员");
    }

    @Test
    @DisplayName("给全局 STUDENT 授予课程管理角色：拒绝 ID-1014（静默角色入口关闭）")
    void assigningManagingRoleToGlobalStudentRejected() {
        when(courses.findMember(COURSE_ID, TARGET_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, TARGET_ID, NOW)));
        assertThatThrownBy(() -> service.assignRole(admin, COURSE_ID, TARGET_ID, CourseRole.TA))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("不能授予课程管理角色");
        assertThatThrownBy(() -> service.assignRole(admin, COURSE_ID, TARGET_ID, CourseRole.TEACHER))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("不能授予课程管理角色");
    }

    @Test
    @DisplayName("给全局 TA 授予课程 TA：放行（正常任命路径）")
    void assigningCourseTaToGlobalTaAllowed() {
        when(users.findById(TARGET_ID)).thenReturn(Optional.of(user(TARGET_ID, Role.TA)));
        when(courses.findMember(COURSE_ID, TARGET_ID))
                .thenReturn(Optional.of(CourseMember.reconstitute(COURSE_ID, TARGET_ID, CourseRole.STUDENT, NOW)));

        service.assignRole(admin, COURSE_ID, TARGET_ID, CourseRole.TA);

        assertThat(courses.findMember(COURSE_ID, TARGET_ID).orElseThrow().role()).isEqualTo(CourseRole.TA);
    }

    @Test
    @DisplayName("ADMIN 降级课程教师：走 adminChangeRole 通道，改派闭环")
    void adminCanDemoteCourseTeacher() {
        when(courses.findMember(COURSE_ID, CREATOR_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW)));
        when(users.findById(CREATOR_ID)).thenReturn(Optional.of(user(CREATOR_ID, Role.STUDENT)));

        service.assignRole(admin, COURSE_ID, CREATOR_ID, CourseRole.STUDENT);

        assertThat(courses.findMember(COURSE_ID, CREATOR_ID).orElseThrow().role()).isEqualTo(CourseRole.STUDENT);
    }

    @Test
    @DisplayName("改派教师：非管理员且非当前课程教师 → 403 ID-3003")
    void unrelatedUserCannotTransferTeacher() {
        Actor otherTeacher = new Actor(99L, "其他教师", Role.TEACHER);
        assertThatThrownBy(() -> service.transferTeacher(otherTeacher, COURSE_ID, NEW_TEACHER_ID))
                .isInstanceOf(ForbiddenException.class).hasMessageContaining("只有课程教师或管理员");
    }

    @Test
    @DisplayName("改派教师：新教师全局 STUDENT → 拒绝 ID-1014")
    void transferToGlobalStudentRejected() {
        when(users.findById(NEW_TEACHER_ID)).thenReturn(Optional.of(user(NEW_TEACHER_ID, Role.STUDENT)));
        assertThatThrownBy(() -> service.transferTeacher(admin, COURSE_ID, NEW_TEACHER_ID))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("不能担任课程教师");
    }

    @Test
    @DisplayName("改派教师：新教师用户不存在 → 404 ID-4001")
    void transferToMissingUserRejected() {
        when(users.findById(NEW_TEACHER_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.transferTeacher(admin, COURSE_ID, NEW_TEACHER_ID))
                .isInstanceOf(NotFoundException.class).hasMessageContaining("用户不存在");
    }

    @Test
    @DisplayName("改派教师：同 ID / 非法 ID 在领域层被拒绝，成员行不被改动")
    void transferToSameOrInvalidIdRejected() {
        when(users.findById(CREATOR_ID)).thenReturn(Optional.of(user(CREATOR_ID, Role.TEACHER)));
        CourseMember oldRow = CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW);
        when(courses.findMember(COURSE_ID, CREATOR_ID)).thenReturn(Optional.of(oldRow));
        when(users.findById(0L)).thenReturn(Optional.of(user(0L, Role.TEACHER)));

        assertThatThrownBy(() -> service.transferTeacher(admin, COURSE_ID, CREATOR_ID))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("ID-1017"));
        assertThatThrownBy(() -> service.transferTeacher(admin, COURSE_ID, 0L))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("ID-1016"));
        assertThat(oldRow.role()).isEqualTo(CourseRole.TEACHER);
    }

    @Test
    @DisplayName("改派教师：原教师降为 TA、新教师升为 TEACHER，teacherId 落库")
    void transferTeacherSucceeds() {
        when(users.findById(NEW_TEACHER_ID)).thenReturn(Optional.of(user(NEW_TEACHER_ID, Role.TEACHER)));
        CourseMember oldRow = CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW);
        CourseMember newRow = CourseMember.student(COURSE_ID, NEW_TEACHER_ID, NOW);
        when(courses.findMember(COURSE_ID, CREATOR_ID)).thenReturn(Optional.of(oldRow));
        when(courses.findMember(COURSE_ID, NEW_TEACHER_ID)).thenReturn(Optional.of(newRow));

        service.transferTeacher(admin, COURSE_ID, NEW_TEACHER_ID);

        Course course = courses.findById(COURSE_ID).orElseThrow();
        assertThat(course.teacherId()).isEqualTo(NEW_TEACHER_ID);
        assertThat(oldRow.role()).isEqualTo(CourseRole.TA);
        assertThat(newRow.role()).isEqualTo(CourseRole.TEACHER);
        verify(courses).save(course);
        verify(courses).saveMember(oldRow);
        verify(courses).saveMember(newRow);
    }
}
