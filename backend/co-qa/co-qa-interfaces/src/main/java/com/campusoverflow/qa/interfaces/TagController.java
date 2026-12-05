package com.campusoverflow.qa.interfaces;

import com.campusoverflow.qa.application.query.QuestionQueryService;
import com.campusoverflow.qa.application.query.TagView;
import com.campusoverflow.shared.security.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "标签 Tag")
@RestController
@RequestMapping("/api/v1/tags")
public class TagController {

    private final QuestionQueryService queries;

    public TagController(QuestionQueryService queries) {
        this.queries = queries;
    }

    @Operation(summary = "热门标签（按当前访问者的课程可见范围过滤）")
    @GetMapping("/popular")
    public List<TagView> popular(@RequestParam(defaultValue = "20") int limit,
                                 @Parameter(hidden = true) Optional<Actor> actor) {
        return queries.popularTags(limit, actor.orElse(null));
    }
}
