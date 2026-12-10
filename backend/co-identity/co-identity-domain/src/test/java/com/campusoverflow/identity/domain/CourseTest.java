package com.campusoverflow.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CourseTest {

    private static final Instant NOW = Instant.parse("2026-09-01T08:00:00Z");

    @Test
    void teacherCreatesCourseAndBecomesItsTeacher() {
        Course c = Course.create(new Actor(5, "王老师", Role.TEACHER), "ds-101", "数据结构", "2026-秋", NOW);
        assertThat(c.code()).isEqualTo("DS-101");
        assertThat(c.teacherId()).isEqualTo(5);
    }

    @Test
    void studentCannotCreateCourse() {
        assertThatThrownBy(() -> Course.create(new Actor(2, "alice", Role.STUDENT), "DS", "数据结构", "2026-秋", NOW))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("改派教师：teacherId 可更新，其他字段不变")
    void transferTeacherUpdatesOnlyTeacherId() {
        Course c = Course.reconstitute(1L, "DS-101", "数据结构", "2026-秋", 5L, NOW);
        c.transferTeacher(9L);
        assertThat(c.teacherId()).isEqualTo(9L);
        assertThat(c.code()).isEqualTo("DS-101");
        assertThat(c.name()).isEqualTo("数据结构");
        assertThat(c.term()).isEqualTo("2026-秋");
        assertThat(c.createdAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("改派教师：非法 ID 与同教师均被拒绝")
    void transferTeacherRejectsInvalidIds() {
        Course c = Course.reconstitute(1L, "DS-101", "数据结构", "2026-秋", 5L, NOW);
        assertThatThrownBy(() -> c.transferTeacher(0L))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("ID-1016"));
        assertThatThrownBy(() -> c.transferTeacher(-1L))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("ID-1016"));
        assertThatThrownBy(() -> c.transferTeacher(5L))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(((BusinessRuleException) e).code()).isEqualTo("ID-1017"));
        assertThat(c.teacherId()).isEqualTo(5L);
    }

    @Test
    @DisplayName("未持久化课程不能改派教师")
    void unpersistedCourseCannotTransferTeacher() {
        Course c = Course.create(new Actor(5, "王老师", Role.TEACHER), "DS-101", "数据结构", "2026-秋", NOW);
        assertThatThrownBy(() -> c.transferTeacher(9L)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void courseTeacherRoleCannotBeDowngraded() {
        CourseMember m = CourseMember.teacher(1, 5, NOW);
        assertThatThrownBy(() -> m.changeRole(CourseRole.STUDENT)).isInstanceOf(BusinessRuleException.class);
        CourseMember s = CourseMember.student(1, 6, NOW);
        s.changeRole(CourseRole.TA);
        assertThat(s.role().canManage()).isTrue();
    }
}
