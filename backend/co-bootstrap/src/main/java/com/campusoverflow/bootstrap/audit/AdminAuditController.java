package com.campusoverflow.bootstrap.audit;

import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员审计日志接口。访问控制由 SecurityConfig 的 /api/v1/admin/**（ADMIN）负责；
 * 本模块只提供分页读取，不做写入。
 */
@Tag(name = "管理 Admin - 审计日志")
@RestController
@RequestMapping("/api/v1/admin/audit")
public class AdminAuditController {

    private final AuditLogQueryService audits;

    public AdminAuditController(AuditLogQueryService audits) {
        this.audits = audits;
    }

    @Operation(summary = "分页/筛选查看审计日志（只读）")
    @GetMapping
    public PageResult<AuditEntryView> latest(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return audits.latest(new PageRequest(page, size), action, actor, from, to);
    }
}
