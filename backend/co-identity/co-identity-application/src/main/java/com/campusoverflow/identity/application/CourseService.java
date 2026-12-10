package com.campusoverflow.identity.application;

import com.campusoverflow.identity.domain.Course;
import com.campusoverflow.identity.domain.CourseMember;
import com.campusoverflow.identity.domain.CourseRepository;
import com.campusoverflow.identity.domain.CourseRole;
import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.audit.AuditTrail;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：课程与课程成员管理。 */
@Service
public class CourseService {

    private final CourseRepository courses;
    private final UserRepository users;
    private final Clock clock;
    private final AuditTrail audit;

    public CourseService(CourseRepository courses, UserRepository users, Clock clock, AuditTrail audit) {
        this.courses = courses;
        this.users = users;
        this.clock = clock;
        this.audit = audit;
    }

    @Transactional
    public long create(Actor actor, CreateCourseCommand cmd) {
        Course course = Course.create(actor, cmd.code(), cmd.name(), cmd.term(), clock.instant());
        if (courses.existsByCodeAndTerm(course.code(), course.term())) {
            throw new ConflictException("ID-2004", "该学期已存在同代码课程");
        }
        Course saved = courses.save(course);
        courses.saveMember(CourseMember.teacher(saved.id(), actor.userId(), clock.instant()));
        return saved.id();
    }

    @Transactional
    public void join(Actor actor, long courseId) {
        loadCourse(courseId);
        if (courses.findMember(courseId, actor.userId()).isPresent()) {
            throw new ConflictException("ID-2005", "你已加入该课程");
        }
        courses.saveMember(CourseMember.student(courseId, actor.userId(), clock.instant()));
    }

    /** 课程教师或管理员调整成员角色（例如任命助教）。课程教师本人不能降级（ID-1013）；
     * 管理员可通过把另一名成员任命为 TEACHER 完成改派：系统会提升新教师、把原教师降为
     * TA/STUDENT，并同步 id_course.teacher_id（Q-73 完整改派，2026-12-10）。课程不能无主，
     * 因此管理员不能直接降级当前教师；非管理员也不能改派课程教师。 */
    @Transactional
    public void assignRole(Actor actor, long courseId, long userId, CourseRole role) {
        Course course = loadCourse(courseId);
        CourseMember actorMember = actor.isAdmin()
                ? null
                : courses.findMember(courseId, actor.userId()).orElse(null);
        if (!actor.isAdmin() && !isCourseTeacher(actor, course, actorMember)) {
            throw new ForbiddenException("ID-3003", "只有课程教师或管理员可以调整成员角色");
        }
        CourseMember member = courses.findMember(courseId, userId)
                .orElseThrow(() -> new NotFoundException("ID-4003", "该用户不是课程成员"));
        if (role.canManage()) {
            User target = users.findById(userId)
                    .orElseThrow(() -> new NotFoundException("ID-4001", "用户不存在"));
            if (target.role() == Role.STUDENT) {
                throw new BusinessRuleException("ID-1014",
                        "目标用户全局角色为 STUDENT，不能授予课程管理角色（先提升其全局角色）");
            }
        }

        boolean currentTeacher = course.teacherId() == userId;
        if (role == CourseRole.TEACHER) {
            if (!actor.isAdmin() && !currentTeacher) {
                // 课程教师不能自己改派；改派必须由管理员完成，避免绕过所有权转移
                throw new ForbiddenException("ID-3003", "只有管理员可以改派课程教师");
            }
            if (actor.isAdmin() && !currentTeacher) {
                transferTeacher(actor, course, member);
                return;
            }
            // 已是当前教师：重复任命按幂等处理
            if (actor.isAdmin()) {
                member.adminChangeRole(CourseRole.TEACHER);
            } else {
                member.changeRole(CourseRole.TEACHER);
            }
            courses.saveMember(member);
            audit.record("COURSE_ROLE_ASSIGNED", actor.userId(), "COURSE", String.valueOf(courseId),
                    "user " + userId + " -> " + role);
            return;
        }

        if (actor.isAdmin() && currentTeacher) {
            throw new BusinessRuleException("ID-1015",
                    "当前课程教师不能直接降级；请先把另一名成员任命为课程教师，系统会自动转交");
        }
        if (actor.isAdmin() && member.role() == CourseRole.TEACHER) {
            member.adminChangeRole(role);
        } else {
            member.changeRole(role);
        }
        courses.saveMember(member);
        audit.record("COURSE_ROLE_ASSIGNED", actor.userId(), "COURSE", String.valueOf(courseId),
                "user " + userId + " -> " + role);
    }

    /**
     * 管理员改派：先降级原教师（全局 TA/TEACHER 保留 TA，其他转 STUDENT），再提升新教师，
     * 最后同步课程 teacher_id。旧教师降级后即可通过 removeMember 移除。
     */
    private void transferTeacher(Actor actor, Course course, CourseMember newTeacher) {
        long oldTeacherId = course.teacherId();
        courses.findMember(course.id(), oldTeacherId).ifPresent(oldMember -> {
            if (oldMember.role() == CourseRole.TEACHER && oldMember.userId() != newTeacher.userId()) {
                User oldUser = users.findById(oldTeacherId).orElse(null);
                CourseRole demoted = oldUser != null
                        && (oldUser.role() == Role.TEACHER || oldUser.role() == Role.TA)
                        ? CourseRole.TA : CourseRole.STUDENT;
                oldMember.adminChangeRole(demoted);
                courses.saveMember(oldMember);
            }
        });
        newTeacher.adminChangeRole(CourseRole.TEACHER);
        courses.saveMember(newTeacher);
        course.transferTeacher(newTeacher.userId());
        courses.updateTeacher(course.id(), newTeacher.userId());
        audit.record("COURSE_TEACHER_TRANSFERRED", actor.userId(), "COURSE", String.valueOf(course.id()),
                "teacher " + oldTeacherId + " -> " + newTeacher.userId());
    }

    /** 课程教师=课程拥有者 + 课程成员行 TEACHER；全局 TA 被改派为课程教师后同样可管理。 */
    private static boolean isCourseTeacher(Actor actor, Course course, CourseMember actorMember) {
        return actorMember != null
                && actorMember.role() == CourseRole.TEACHER
                && course.teacherId() == actor.userId()
                && (actor.role() == Role.TEACHER || actor.role() == Role.TA);
    }

    /** 退出课程（本人）或移除成员（课程教师/管理员，Q-73 课程成员生命周期闭环，2026-11-29）。
     * 课程 TEACHER 行不可退出/被移除（ID-1015）：课程不能无主，先由管理员 assignRole 改派后
     * 再移除；与 join/create 同口径，课程成员变更暂不写审计（v1.1 统一补）。 */
    @Transactional
    public void removeMember(Actor actor, long courseId, long userId) {
        Course course = loadCourse(courseId);
        CourseMember member = courses.findMember(courseId, userId)
                .orElseThrow(() -> new NotFoundException("ID-4003", "该用户不是课程成员"));
        CourseMember actorMember = actor.isAdmin()
                ? null
                : courses.findMember(courseId, actor.userId()).orElse(null);
        boolean self = actor.userId() == userId;
        if (!self && !actor.isAdmin() && !isCourseTeacher(actor, course, actorMember)) {
            throw new ForbiddenException("ID-3003", "只有课程教师或管理员可以移除成员");
        }
        if (member.role() == CourseRole.TEACHER) {
            throw new BusinessRuleException("ID-1015", self
                    ? "课程教师不能退出自己创建的课程（先由管理员改派教师）"
                    : "课程教师不能被移除（先由管理员改派教师）");
        }
        courses.deleteMember(courseId, userId);
        audit.record("COURSE_MEMBER_REMOVED", actor.userId(), "COURSE", String.valueOf(courseId),
                "user " + userId);
    }

    @Transactional(readOnly = true)
    public List<CourseView> listAll(Actor actorOrNull) {
        List<Course> all = courses.findAll();
        Map<Long, CourseRole> mine = actorOrNull == null ? Map.of()
                : courses.findMembershipsOfUser(actorOrNull.userId()).stream()
                        .collect(Collectors.toMap(CourseMember::courseId, CourseMember::role));
        return toViews(all, mine);
    }

    @Transactional(readOnly = true)
    public List<CourseView> myCourses(long userId) {
        Map<Long, CourseRole> mine = courses.findMembershipsOfUser(userId).stream()
                .collect(Collectors.toMap(CourseMember::courseId, CourseMember::role));
        List<Course> list = courses.findAll().stream().filter(c -> mine.containsKey(c.id())).toList();
        return toViews(list, mine);
    }

    @Transactional(readOnly = true)
    public List<CourseMemberView> members(long courseId) {
        loadCourse(courseId);
        List<CourseMember> members = courses.findMembers(courseId);
        Map<Long, User> byId = users.findAllById(members.stream().map(CourseMember::userId).toList()).stream()
                .collect(Collectors.toMap(User::id, Function.identity()));
        return members.stream()
                .map(m -> {
                    User user = byId.get(m.userId());
                    return new CourseMemberView(m.userId(),
                            user != null ? user.displayName() : "未知用户", m.role(),
                            user != null ? user.role() : null);
                })
                .toList();
    }

    private List<CourseView> toViews(List<Course> list, Map<Long, CourseRole> mine) {
        Map<Long, String> teacherNames = users.findAllById(list.stream().map(Course::teacherId).distinct().toList())
                .stream().collect(Collectors.toMap(User::id, User::displayName));
        return list.stream()
                .map(c -> new CourseView(c.id(), c.code(), c.name(), c.term(), c.teacherId(),
                        teacherNames.getOrDefault(c.teacherId(), "—"),
                        mine.containsKey(c.id()) ? mine.get(c.id()).name() : null))
                .toList();
    }

    private Course loadCourse(long courseId) {
        return courses.findById(courseId).orElseThrow(() -> new NotFoundException("ID-4002", "课程不存在"));
    }
}
