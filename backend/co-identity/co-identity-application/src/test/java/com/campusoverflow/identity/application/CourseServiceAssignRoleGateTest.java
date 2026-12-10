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

/** assignRole 的授权与课程角色语义（越权修复 + Q-73 改派闭环，2026-11-29）。 */
class CourseServiceAssignRoleGateTest {

    private static final long ADMIN_ID = 3L;
    private static final long CREATOR_ID = 2L;
    private static final long TARGET_ID = 6L;
    private static final long COURSE_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    private UserRepository users;
    private CourseRepository courses;
    private CourseService service;
    private Course course;
    private final List<String> audits = new ArrayList<>();
    private final Actor admin = new Actor(ADMIN_ID, "管理员", Role.ADMIN);

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        courses = mock(CourseRepository.class);
        service = new CourseService(courses, users, Clock.fixed(NOW, ZoneOffset.UTC),
                (action, actorId, targetType, targetId, detail) -> audits.add(action));

        course = Course.reconstitute(COURSE_ID, "CS2001", "数据结构", "2026-秋", CREATOR_ID, NOW);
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
    @DisplayName("ADMIN 直接降级当前课程教师：拒绝 ID-1015，必须先任命新教师")
    void adminCannotDemoteCurrentTeacherDirectly() {
        when(courses.findMember(COURSE_ID, CREATOR_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW)));

        assertThatThrownBy(() -> service.assignRole(admin, COURSE_ID, CREATOR_ID, CourseRole.STUDENT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("先把另一名成员任命为课程教师");
    }

    @Test
    @DisplayName("ADMIN 改派课程教师：新教师提升、旧教师降 TA、course.teacherId 同步")
    void adminTransfersCourseTeacherAndDemotesOld() {
        when(users.findById(TARGET_ID)).thenReturn(Optional.of(user(TARGET_ID, Role.TEACHER)));
        when(courses.findMember(COURSE_ID, TARGET_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, TARGET_ID, NOW)));
        when(courses.findMember(COURSE_ID, CREATOR_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW)));

        service.assignRole(admin, COURSE_ID, TARGET_ID, CourseRole.TEACHER);

        assertThat(course.teacherId()).isEqualTo(TARGET_ID);
        assertThat(courses.findMember(COURSE_ID, TARGET_ID).orElseThrow().role()).isEqualTo(CourseRole.TEACHER);
        assertThat(courses.findMember(COURSE_ID, CREATOR_ID).orElseThrow().role()).isEqualTo(CourseRole.TA);
        // BUG-007：teacherId 走 save 落库；#311：审计照常记录。
        verify(courses).save(course);
        assertThat(audits).contains("COURSE_TEACHER_TRANSFERRED");
    }

    @Test
    @DisplayName("ADMIN 可把全局 TA 改派为课程教师（TA 课程教师随后可管理）")
    void adminCanTransferToGlobalTa() {
        when(users.findById(TARGET_ID)).thenReturn(Optional.of(user(TARGET_ID, Role.TA)));
        when(courses.findMember(COURSE_ID, TARGET_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, TARGET_ID, NOW)));
        when(courses.findMember(COURSE_ID, CREATOR_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW)));

        service.assignRole(admin, COURSE_ID, TARGET_ID, CourseRole.TEACHER);

        assertThat(course.teacherId()).isEqualTo(TARGET_ID);
        assertThat(courses.findMember(COURSE_ID, TARGET_ID).orElseThrow().role()).isEqualTo(CourseRole.TEACHER);
    }

    @Test
    @DisplayName("课程教师（全局 TA）可以调整普通成员角色")
    void globalTaCourseTeacherCanAssignRole() {
        course = Course.reconstitute(COURSE_ID, "CS2001", "数据结构", "2026-秋", TARGET_ID, NOW);
        when(courses.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(users.findById(TARGET_ID)).thenReturn(Optional.of(user(TARGET_ID, Role.TA)));
        when(users.findById(7L)).thenReturn(Optional.of(user(7L, Role.TA)));
        when(courses.findMember(COURSE_ID, TARGET_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, TARGET_ID, NOW)));
        when(courses.findMember(COURSE_ID, 7L))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, 7L, NOW)));

        service.assignRole(new Actor(TARGET_ID, "课程教师", Role.TA), COURSE_ID, 7L, CourseRole.TA);

        assertThat(courses.findMember(COURSE_ID, 7L).orElseThrow().role()).isEqualTo(CourseRole.TA);
    }

    @Test
    @DisplayName("非 ADMIN 课程教师不能改派另一位成员为课程教师")
    void courseTeacherCannotTransferTeacher() {
        when(courses.findMember(COURSE_ID, CREATOR_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, CREATOR_ID, NOW)));
        when(courses.findMember(COURSE_ID, TARGET_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, TARGET_ID, NOW)));
        when(users.findById(TARGET_ID)).thenReturn(Optional.of(user(TARGET_ID, Role.TEACHER)));

        assertThatThrownBy(() -> service.assignRole(
                new Actor(CREATOR_ID, "课程教师", Role.TEACHER), COURSE_ID, TARGET_ID, CourseRole.TEACHER))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("只有管理员可以改派课程教师");
    }
}
