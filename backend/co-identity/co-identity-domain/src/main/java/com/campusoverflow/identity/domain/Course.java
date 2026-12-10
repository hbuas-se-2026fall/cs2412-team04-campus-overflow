package com.campusoverflow.identity.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.Guard;
import com.campusoverflow.shared.security.Actor;
import java.time.Instant;
import java.util.regex.Pattern;

/** 课程：课程专属问答区的载体。同一课程代码在同一学期唯一。 */
public class Course {

    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9-]{2,20}$");

    private Long id;
    private final String code;
    private final String name;
    private final String term;
    private long teacherId;
    private final Instant createdAt;

    private Course(Long id, String code, String name, String term, long teacherId, Instant createdAt) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.term = term;
        this.teacherId = teacherId;
        this.createdAt = createdAt;
    }

    public static Course create(Actor actor, String code, String name, String term, Instant now) {
        if (actor == null || !actor.isTeacherOrAdmin()) {
            throw new ForbiddenException("ID-3002", "仅教师或管理员可以创建课程");
        }
        if (code == null || !CODE.matcher(code).matches()) {
            throw new BusinessRuleException("ID-1010", "课程代码应为 2–20 位字母、数字或连字符");
        }
        return new Course(null, code.toUpperCase(), Guard.requireText(name, 2, 50, "ID-1011", "课程名称"),
                Guard.requireText(term, 2, 20, "ID-1012", "学期"), actor.userId(), now);
    }

    public static Course reconstitute(Long id, String code, String name, String term, long teacherId, Instant createdAt) {
        return new Course(id, code, name, term, teacherId, createdAt);
    }

    public void assignId(long id) {
        if (this.id != null) {
            throw new IllegalStateException("ID 已分配");
        }
        this.id = id;
    }

    /**
     * 改派课程教师（Q-73 / Bug 1）。课程代码、名称、学期与创建时间仍不可变，仅 teacherId 可变更；
     * 成员行（原教师降级、新教师置 TEACHER）由应用层在同一事务内完成。
     */
    public void transferTeacher(long newTeacherId) {
        if (id == null) {
            throw new IllegalStateException("课程尚未持久化，不能改派教师");
        }
        if (newTeacherId <= 0) {
            throw new BusinessRuleException("ID-1016", "新教师 ID 非法");
        }
        if (newTeacherId == teacherId) {
            throw new BusinessRuleException("ID-1017", "新教师不能与原教师相同");
        }
        this.teacherId = newTeacherId;
    }

    public Long id() { return id; }
    public String code() { return code; }
    public String name() { return name; }
    public String term() { return term; }
    public long teacherId() { return teacherId; }
    public Instant createdAt() { return createdAt; }
}
