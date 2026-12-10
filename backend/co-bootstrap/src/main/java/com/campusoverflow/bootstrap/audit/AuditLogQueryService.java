package com.campusoverflow.bootstrap.audit;

import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计日志只读查询。审计表由 JdbcAuditTrail 只追加写入；
 * 这里只给管理端提供分页查看，不修改任何审计数据。
 */
@Service
public class AuditLogQueryService {

    private final JdbcTemplate jdbc;

    public AuditLogQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PageResult<AuditEntryView> latest(PageRequest page) {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM audit_log", Long.class);
        List<AuditEntryView> items = jdbc.query("""
                SELECT a.id, a.created_at, a.action, a.actor_id, u.display_name AS actor_name,
                       a.target_type, a.target_id, a.detail
                FROM audit_log a
                LEFT JOIN id_user u ON u.id = a.actor_id
                ORDER BY a.id DESC
                LIMIT ? OFFSET ?
                """, (rs, rowNum) -> new AuditEntryView(
                        rs.getLong("id"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getString("action"),
                        rs.getObject("actor_id", Long.class),
                        rs.getString("actor_name"),
                        rs.getString("target_type"),
                        rs.getString("target_id"),
                        rs.getString("detail")),
                page.size(), page.offset());
        return new PageResult<>(items, total == null ? 0 : total, page.page(), page.size());
    }
}
