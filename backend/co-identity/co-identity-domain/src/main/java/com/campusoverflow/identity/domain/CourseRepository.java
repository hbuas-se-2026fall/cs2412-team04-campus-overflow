package com.campusoverflow.identity.domain;

import java.util.List;
import java.util.Optional;

public interface CourseRepository {
    Course save(Course course);

    Optional<Course> findById(long id);

    List<Course> findAll();

    boolean existsByCodeAndTerm(String code, String term);

    Optional<CourseMember> findMember(long courseId, long userId);

    CourseMember saveMember(CourseMember member);

    /** 移除课程成员关系。 */
    void removeMember(long courseId, long userId);

    /** 改派课程教师（只更新课程上的 teacher_id；成员角色由应用层同步）。 */
    void transferTeacher(long courseId, long newTeacherId);

    List<CourseMember> findMembers(long courseId);

    List<CourseMember> findMembershipsOfUser(long userId);
}
