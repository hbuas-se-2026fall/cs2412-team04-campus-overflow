package com.campusoverflow.identity.domain;

import java.util.List;
import java.util.Optional;

public interface CourseRepository {
    Course save(Course course);

    /** 管理员改派课程教师时更新课程拥有者；其它课程字段仍不可变。 */
    void updateTeacher(long courseId, long teacherId);

    Optional<Course> findById(long id);

    List<Course> findAll();

    boolean existsByCodeAndTerm(String code, String term);

    Optional<CourseMember> findMember(long courseId, long userId);

    CourseMember saveMember(CourseMember member);

    /** 移除课程成员行（退出课程/管理员移除）。课程 TEACHER 行的保护由应用层校验（ID-1015）。 */
    void deleteMember(long courseId, long userId);

    List<CourseMember> findMembers(long courseId);

    List<CourseMember> findMembershipsOfUser(long userId);
}
