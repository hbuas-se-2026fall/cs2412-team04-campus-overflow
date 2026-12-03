package com.campusoverflow.identity.application;

import com.campusoverflow.identity.domain.Course;
import com.campusoverflow.identity.domain.CourseMember;
import com.campusoverflow.identity.domain.CourseRepository;
import com.campusoverflow.identity.domain.CourseRole;
import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ConflictException;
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

    public CourseService(CourseRepository courses, UserRepository users, Clock clock) {
        this.courses = courses;
        this.users = users;
        this.clock = clock;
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

    /** 课程教师或管理员调整成员角色（例如任命助教）。 */
    @Transactional
    public void assignRole(Actor actor, long courseId, long userId, CourseRole role) {
        Course course = loadCourse(courseId);
        requireCourseTeacherManager(actor, course);
        CourseMember member = courses.findMember(courseId, userId)
                .orElseThrow(() -> new NotFoundException("ID-4003", "该用户不是课程成员"));
        if (member.userId() == course.teacherId()) {
            throw new BusinessRuleException("ID-1013", "当前课程教师请使用改派接口，不能直接修改角色");
        }
        if (role.canManage()) {
            User target = users.findById(userId)
                    .orElseThrow(() -> new NotFoundException("ID-4001", "用户不存在"));
            if (target.role() == Role.STUDENT) {
                throw new BusinessRuleException("ID-1014",
                        "目标用户全局角色为 STUDENT，不能授予课程管理角色（先提升其全局角色）");
            }
        }
        if (actor.isAdmin() && member.role() == CourseRole.TEACHER) {
            member.adminChangeRole(role);
        } else {
            member.changeRole(role);
        }
        courses.saveMember(member);
    }

    /** 管理员改派课程教师：同步 teacher_id、旧教师降级、新教师升为课程 TEACHER。 */
    @Transactional
    public void transferTeacher(Actor actor, long courseId, long newTeacherId) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("ID-3004", "只有管理员可以改派课程教师");
        }
        Course course = loadCourse(courseId);
        if (course.teacherId() == newTeacherId) {
            throw new ConflictException("ID-2008", "该用户已经是当前课程教师");
        }
        User target = users.findById(newTeacherId)
                .orElseThrow(() -> new NotFoundException("ID-4001", "用户不存在"));
        if (target.role() != Role.TEACHER && target.role() != Role.ADMIN) {
            throw new BusinessRuleException("ID-1015", "课程教师必须由全局 TEACHER/ADMIN 担任");
        }
        CourseMember newTeacher = courses.findMember(courseId, newTeacherId)
                .orElseThrow(() -> new NotFoundException("ID-4003", "目标用户不是课程成员，请先加入课程"));
        CourseMember oldTeacher = courses.findMember(courseId, course.teacherId()).orElse(null);
        if (oldTeacher != null) {
            oldTeacher.adminChangeRole(CourseRole.STUDENT);
            courses.saveMember(oldTeacher);
        }
        if (newTeacher.role() != CourseRole.TEACHER) {
            newTeacher.adminChangeRole(CourseRole.TEACHER);
        }
        courses.saveMember(newTeacher);
        courses.transferTeacher(courseId, newTeacherId);
    }

    /** 移除课程成员；课程教师不能直接移除，需先由管理员改派。 */
    @Transactional
    public void removeMember(Actor actor, long courseId, long userId) {
        Course course = loadCourse(courseId);
        requireCourseTeacherManager(actor, course);
        requireMember(courseId, userId);
        if (course.teacherId() == userId) {
            throw new BusinessRuleException("ID-1008", "课程教师不能直接移除，请先改派课程教师");
        }
        courses.removeMember(courseId, userId);
    }

    /** 学生/助教退出课程；课程教师需先由管理员改派。 */
    @Transactional
    public void leave(Actor actor, long courseId) {
        Course course = loadCourse(courseId);
        requireMember(courseId, actor.userId());
        if (course.teacherId() == actor.userId()) {
            throw new BusinessRuleException("ID-1008", "课程教师不能退出，请先改派课程教师");
        }
        courses.removeMember(courseId, actor.userId());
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
                .map(m -> new CourseMemberView(m.userId(),
                        byId.containsKey(m.userId()) ? byId.get(m.userId()).displayName() : "未知用户", m.role()))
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

    private CourseMember requireMember(long courseId, long userId) {
        return courses.findMember(courseId, userId)
                .orElseThrow(() -> new NotFoundException("ID-4003", "该用户不是课程成员"));
    }

    /** 只有 ADMIN，或当前仍是全局 TEACHER 且课程成员角色为 TEACHER 的课程教师可以管理成员。 */
    private void requireCourseTeacherManager(Actor actor, Course course) {
        if (actor.isAdmin()) {
            return;
        }
        CourseMember manager = courses.findMember(course.id(), actor.userId()).orElse(null);
        if (actor.role() != Role.TEACHER || course.teacherId() != actor.userId()
                || manager == null || manager.role() != CourseRole.TEACHER) {
            throw new ForbiddenException("ID-3003", "只有课程教师或管理员可以调整成员角色");
        }
    }
}
