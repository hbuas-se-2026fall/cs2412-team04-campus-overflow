package com.campusoverflow.identity.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;
import java.time.Instant;
import java.util.Objects;

/** 课程成员关系：授权判定（谁能在该课程中采纳、认证、悬赏）的依据。 */
public class CourseMember {

    private final long courseId;
    private final long userId;
    private CourseRole role;
    private final Instant joinedAt;

    private CourseMember(long courseId, long userId, CourseRole role, Instant joinedAt) {
        this.courseId = courseId;
        this.userId = userId;
        this.role = role;
        this.joinedAt = joinedAt;
    }

    public static CourseMember student(long courseId, long userId, Instant now) {
        return new CourseMember(courseId, userId, CourseRole.STUDENT, now);
    }

    public static CourseMember teacher(long courseId, long userId, Instant now) {
        return new CourseMember(courseId, userId, CourseRole.TEACHER, now);
    }

    public static CourseMember reconstitute(long courseId, long userId, CourseRole role, Instant joinedAt) {
        return new CourseMember(courseId, userId, role, joinedAt);
    }

    /** 调整课程内角色（如任命助教）。课程教师本人的角色不可被降级。 */
    public void changeRole(CourseRole newRole) {
        if (role == CourseRole.TEACHER && newRole != CourseRole.TEACHER) {
            throw new BusinessRuleException("ID-1013", "不能修改课程教师的角色");
        }
        this.role = Objects.requireNonNull(newRole);
    }

    /**
     * 管理员通道的课程角色调整：允许降级/改派课程教师（Q-73）。
     * ID-1013 只约束非管理员路径（防止课程内部私改教师角色）；调用方（应用层）必须先校验
     * actor 为 ADMIN，本方法不做权限判断——与 {@code reconstitute} 不做业务校验同理。
     * 全局角色与课程角色的联动口径：课程管理角色（TA/TEACHER）仅对全局 TA/TEACHER 生效，
     * 目标全局角色校验在应用层（ID-1014）。
     */
    public void adminChangeRole(CourseRole newRole) {
        this.role = Objects.requireNonNull(newRole);
    }

    public long courseId() { return courseId; }
    public long userId() { return userId; }
    public CourseRole role() { return role; }
    public Instant joinedAt() { return joinedAt; }
}
