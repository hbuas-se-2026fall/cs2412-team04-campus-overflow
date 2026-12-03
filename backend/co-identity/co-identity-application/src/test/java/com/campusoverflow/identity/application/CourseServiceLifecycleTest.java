package com.campusoverflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 课程成员角色/退出/移除/教师改派（2026-11-29 产品闭环）。 */
class CourseServiceLifecycleTest {

    private static final long ADMIN_ID = 3L;
    private static final long OLD_TEACHER_ID = 2L;
    private static final long NEW_TEACHER_ID = 6L;
    private static final long STUDENT_ID = 5L;
    private static final long COURSE_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    private final Actor admin = new Actor(ADMIN_ID, "管理员", Role.ADMIN);
    private final Actor oldTeacher = new Actor(OLD_TEACHER_ID, "原教师", Role.TEACHER);
    private final Actor newTeacher = new Actor(NEW_TEACHER_ID, "新教师", Role.TEACHER);

    private CourseRepository courses;
    private UserRepository users;
    private CourseService service;

    @BeforeEach
    void setUp() {
        courses = mock(CourseRepository.class);
        users = mock(UserRepository.class);
        service = new CourseService(courses, users, Clock.fixed(NOW, ZoneOffset.UTC));
        Course course = Course.reconstitute(COURSE_ID, "CS2001", "数据结构", "2026-秋", OLD_TEACHER_ID, NOW);
        when(courses.findById(COURSE_ID)).thenReturn(Optional.of(course));
        when(users.findById(OLD_TEACHER_ID))
                .thenReturn(Optional.of(user(OLD_TEACHER_ID, "原教师", Role.TEACHER)));
        when(users.findById(NEW_TEACHER_ID))
                .thenReturn(Optional.of(user(NEW_TEACHER_ID, "新教师", Role.TEACHER)));
        when(users.findById(STUDENT_ID))
                .thenReturn(Optional.of(user(STUDENT_ID, "学生", Role.STUDENT)));
    }

    private static User user(long id, String name, Role role) {
        return User.reconstitute(id, "u" + id, name, "u" + id + "@campus.edu", "h", role,
                UserStatus.ACTIVE, true, null, null, NOW, 0);
    }

    @Test
    @DisplayName("全局 STUDENT 不能被授予课程 TA/TEACHER（ID-1014）")
    void globalStudentCannotBeGivenManagingCourseRole() {
        when(courses.findMember(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, STUDENT_ID, NOW)));

        assertThatThrownBy(() -> service.assignRole(admin, COURSE_ID, STUDENT_ID, CourseRole.TA))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("不能授予课程管理角色");
        assertThatThrownBy(() -> service.assignRole(admin, COURSE_ID, STUDENT_ID, CourseRole.TEACHER))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("不能授予课程管理角色");
    }

    @Test
    @DisplayName("被降级课程角色后，原教师不能再任命成员（不只看 course.teacherId）")
    void demotedCourseTeacherLosesAssignRoleEvenIfGlobalTeacher() {
        when(courses.findMember(COURSE_ID, OLD_TEACHER_ID))
                .thenReturn(Optional.of(CourseMember.reconstitute(COURSE_ID, OLD_TEACHER_ID, CourseRole.STUDENT, NOW)));
        when(courses.findMember(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, STUDENT_ID, NOW)));

        assertThatThrownBy(() -> service.assignRole(oldTeacher, COURSE_ID, STUDENT_ID, CourseRole.STUDENT))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("只有课程教师或管理员");
    }

    @Test
    @DisplayName("管理员改派教师：同步 teacher_id，旧教师降级，新教师升为课程 TEACHER")
    void adminTransfersTeacherAndOldTeacherLosesAuthority() {
        CourseMember oldMember = CourseMember.teacher(COURSE_ID, OLD_TEACHER_ID, NOW);
        CourseMember newMember = CourseMember.student(COURSE_ID, NEW_TEACHER_ID, NOW);
        when(courses.findMember(COURSE_ID, OLD_TEACHER_ID)).thenReturn(Optional.of(oldMember));
        when(courses.findMember(COURSE_ID, NEW_TEACHER_ID)).thenReturn(Optional.of(newMember));

        service.transferTeacher(admin, COURSE_ID, NEW_TEACHER_ID);

        assertThat(oldMember.role()).isEqualTo(CourseRole.STUDENT);
        assertThat(newMember.role()).isEqualTo(CourseRole.TEACHER);
        verify(courses).saveMember(oldMember);
        verify(courses).saveMember(newMember);
        verify(courses).transferTeacher(COURSE_ID, NEW_TEACHER_ID);
    }

    @Test
    @DisplayName("课程教师不能直接退出，必须先改派")
    void courseTeacherCannotLeaveDirectly() {
        when(courses.findMember(COURSE_ID, OLD_TEACHER_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, OLD_TEACHER_ID, NOW)));

        assertThatThrownBy(() -> service.leave(oldTeacher, COURSE_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("请先改派");
        verify(courses, never()).removeMember(COURSE_ID, OLD_TEACHER_ID);
    }

    @Test
    @DisplayName("课程教师可移除普通成员，但不能直接移除自己")
    void teacherCanRemoveStudentButNotTeacher() {
        when(courses.findMember(COURSE_ID, OLD_TEACHER_ID))
                .thenReturn(Optional.of(CourseMember.teacher(COURSE_ID, OLD_TEACHER_ID, NOW)));
        when(courses.findMember(COURSE_ID, STUDENT_ID))
                .thenReturn(Optional.of(CourseMember.student(COURSE_ID, STUDENT_ID, NOW)));

        service.removeMember(oldTeacher, COURSE_ID, STUDENT_ID);
        verify(courses).removeMember(COURSE_ID, STUDENT_ID);

        assertThatThrownBy(() -> service.removeMember(oldTeacher, COURSE_ID, OLD_TEACHER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("请先改派");
    }
}
