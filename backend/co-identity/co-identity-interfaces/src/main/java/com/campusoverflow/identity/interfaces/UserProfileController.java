package com.campusoverflow.identity.interfaces;

import com.campusoverflow.identity.application.MeView;
import com.campusoverflow.identity.application.UserProfileService;
import com.campusoverflow.shared.security.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 个人资料接口（PB-41）：允许当前登录用户修改自己的学院与班级。 */
@Tag(name = "用户资料 Profile")
@RestController
@RequestMapping("/api/v1/users")
public class UserProfileController {

    private final UserProfileService profiles;

    public UserProfileController(UserProfileService profiles) {
        this.profiles = profiles;
    }

    @Operation(summary = "修改当前登录用户的个人资料（学院、班级）")
    @PatchMapping("/me")
    public MeView updateMe(@Parameter(hidden = true) Actor actor,
                           @Valid @RequestBody UpdateProfileRequest req) {
        return profiles.update(actor, req.college(), req.className());
    }

    public record UpdateProfileRequest(@Size(max = 50) String college,
                                       @Size(max = 50) String className) {
    }
}
