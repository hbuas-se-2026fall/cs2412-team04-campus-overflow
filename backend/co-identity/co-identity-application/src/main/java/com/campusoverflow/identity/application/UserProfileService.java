package com.campusoverflow.identity.application;

import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.domain.UnauthorizedException;
import com.campusoverflow.shared.security.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：本人查看/修改个人资料（学院、班级，PB-41）。 */
@Service
public class UserProfileService {

    private final UserRepository users;
    private final CourseService courseService;

    public UserProfileService(UserRepository users, CourseService courseService) {
        this.users = users;
        this.courseService = courseService;
    }

    @Transactional
    public MeView update(Actor actor, String college, String className) {
        if (actor == null) {
            throw new UnauthorizedException("AUTH-401", "请先登录");
        }
        User user = users.findById(actor.userId())
                .orElseThrow(() -> new NotFoundException("ID-4001", "用户不存在"));
        if (!user.canLogin()) {
            throw new UnauthorizedException("AUTH-401", "账号已被禁用");
        }
        user.updateProfile(college, className);
        users.save(user);
        return new MeView(user.id(), user.username(), user.displayName(), user.email(), user.role(),
                user.verified(), user.college(), user.className(), courseService.myCourses(user.id()));
    }
}
