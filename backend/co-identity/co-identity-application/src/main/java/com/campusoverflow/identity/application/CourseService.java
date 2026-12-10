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

    /** 课程教师或管理员调整成员角色（例如任命助教）。创建人还须当前仍是全局 TEACHER——
     * 被降级成 STUDENT 的原教师即使仍是创建人也不再拥有任命权（越权修复，2026-11-29）。
     * 课程角色语义（审计第 2 条闭环，2026-11-29）：课程管理角色（TA/TEACHER）仅对全局
     * TA/TEACHER 生效——给全局 STUDENT 授予管理角色直接拒绝（ID-1014）；ADMIN 可降级/
     * 改派课程教师（adminChangeRole 通道），使「撤销旧教师 + 任命新教师」成为完整闭环。 */
    @Transactional
    public void assignRole(Actor actor, long courseId, long userId, CourseRole role) {
        Course course = loadCourse(courseId);
        if (!actor.isAdmin()
                && (actor.role() != Role.TEACHER || course.teacherId() != actor.userId())) {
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
        if (actor.isAdmin() && member.role() == CourseRole.TEACHER) {
            member.adminChangeRole(role);
        } else {
            member.changeRole(role);
        }
        courses.saveMember(member);
    }

    /**
     * 改派课程教师（Q-73 / Bug 1）：在单个事务内原子完成
     * 权限校验 → 新教师全局非 STUDENT 校验 → 更新 Course.teacherId → 原教师成员降级（TA）
     * → 新教师成员升为 TEACHER（不存在则建行）。
     *
     * <p>权限口径与 {@link #assignRole} 一致：全局 ADMIN，或全局 TEACHER 且当前就是本课程教师。
     * 原教师与新教师的角色变更都走 adminChangeRole 通道，避免被 ID-1013 拦截。
     * 接口形态待魏志国拍板，本实现先固定为 PUT /api/v1/courses/{courseId}/teacher。
     */
    @Transactional
    public void transferTeacher(Actor actor, long courseId, long newTeacherId) {
        Course course = loadCourse(courseId);
        if (!actor.isAdmin()
                && (actor.role() != Role.TEACHER || course.teacherId() != actor.userId())) {
            throw new ForbiddenException("ID-3003", "只有课程教师或管理员可以改派教师");
        }
        User target = users.findById(newTeacherId)
                .orElseThrow(() -> new NotFoundException("ID-4001", "新教师用户不存在"));
        if (target.role() == Role.STUDENT) {
            throw new BusinessRuleException("ID-1014",
                    "目标用户全局角色为 STUDENT，不能担任课程教师（先提升其全局角色）");
        }
        // 领域校验（非法 ID / 与原教师相同）先于任何成员行变更，避免半成品状态。
        long oldTeacherId = course.teacherId();
        course.transferTeacher(newTeacherId);

        CourseMember oldMember = courses.findMember(courseId, oldTeacherId).orElse(null);
        if (oldMember != null) {
            oldMember.adminChangeRole(CourseRole.TA);
            courses.saveMember(oldMember);
        }

        CourseMember newMember = courses.findMember(courseId, newTeacherId).orElse(null);
        if (newMember == null) {
            courses.saveMember(CourseMember.teacher(courseId, newTeacherId, clock.instant()));
        } else {
            newMember.adminChangeRole(CourseRole.TEACHER);
            courses.saveMember(newMember);
        }
        courses.save(course);
    }

    /** 退出课程（本人）或移除成员（课程教师/管理员，Q-73 课程成员生命周期闭环，2026-11-29）。
     * 课程 TEACHER 行不可退出/被移除（ID-1015）：课程不能无主，先由管理员 assignRole 改派后
     * 再移除；与 join/create 同口径，课程成员变更暂不写审计（v1.1 统一补）。 */
    @Transactional
    public void removeMember(Actor actor, long courseId, long userId) {
        Course course = loadCourse(courseId);
        CourseMember member = courses.findMember(courseId, userId)
                .orElseThrow(() -> new NotFoundException("ID-4003", "该用户不是课程成员"));
        boolean self = actor.userId() == userId;
        if (!self && !actor.isAdmin()
                && !(actor.role() == Role.TEACHER && course.teacherId() == actor.userId())) {
            throw new ForbiddenException("ID-3003", "只有课程教师或管理员可以移除成员");
        }
        if (member.role() == CourseRole.TEACHER) {
            throw new BusinessRuleException("ID-1015", self
                    ? "课程教师不能退出自己创建的课程（先由管理员改派教师）"
                    : "课程教师不能被移除（先由管理员改派教师）");
        }
        courses.deleteMember(courseId, userId);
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
}
