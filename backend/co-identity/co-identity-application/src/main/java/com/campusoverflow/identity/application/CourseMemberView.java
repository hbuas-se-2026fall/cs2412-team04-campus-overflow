package com.campusoverflow.identity.application;

import com.campusoverflow.identity.domain.CourseRole;
import com.campusoverflow.shared.security.Role;

/** 课程成员视图：课程角色用于课程内授权，globalRole 用于前端提前判断能否任命为管理角色。 */
public record CourseMemberView(long userId, String displayName, CourseRole role, Role globalRole) {
}
