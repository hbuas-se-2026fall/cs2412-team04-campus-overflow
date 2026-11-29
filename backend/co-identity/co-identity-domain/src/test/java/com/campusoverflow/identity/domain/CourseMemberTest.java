package com.campusoverflow.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.shared.domain.BusinessRuleException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 课程成员角色调整的双通道语义（Q-73 闭环，2026-11-29）。 */
class CourseMemberTest {

    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    @Test
    @DisplayName("changeRole：课程教师不可被降级（ID-1013，非管理员路径）")
    void changeRoleStillBlocksTeacherDemotion() {
        CourseMember teacher = CourseMember.teacher(1L, 2L, NOW);
        assertThatThrownBy(() -> teacher.changeRole(CourseRole.STUDENT))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("不能修改课程教师的角色");
    }

    @Test
    @DisplayName("adminChangeRole：管理员可降级课程教师（改派闭环）")
    void adminChangeRoleCanDemoteTeacher() {
        CourseMember teacher = CourseMember.teacher(1L, 2L, NOW);
        teacher.adminChangeRole(CourseRole.STUDENT);
        assertThat(teacher.role()).isEqualTo(CourseRole.STUDENT);
    }

    @Test
    @DisplayName("adminChangeRole：改派——降旧教师后可把另一成员升为课程教师")
    void adminCanReassignTeacherRole() {
        CourseMember oldTeacher = CourseMember.teacher(1L, 2L, NOW);
        CourseMember newTeacher = CourseMember.student(1L, 5L, NOW);

        oldTeacher.adminChangeRole(CourseRole.STUDENT);
        newTeacher.adminChangeRole(CourseRole.TEACHER);

        assertThat(oldTeacher.role()).isEqualTo(CourseRole.STUDENT);
        assertThat(newTeacher.role()).isEqualTo(CourseRole.TEACHER);
    }
}
