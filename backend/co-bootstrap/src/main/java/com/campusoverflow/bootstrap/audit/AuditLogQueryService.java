package com.campusoverflow.bootstrap.audit;

import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.util.UtcTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计日志只读查询。审计表由 JdbcAuditTrail 只追加写入；
 * 这里只给管理端提供分页查看与 action/actor/时间筛选，不修改任何审计数据。
 */
@Service
public class AuditLogQueryService {

    private final JdbcTemplate jdbc;

    public AuditLogQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PageResult<AuditEntryView> latest(PageRequest page, String action, String actor,
                                             Instant from, Instant to) {
        String fromJoin = " FROM audit_log a LEFT JOIN id_user u ON u.id = a.actor_id";
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();

        if (action != null && !action.isBlank()) {
            where.append(" AND a.action = ?");
            args.add(action.trim());
        }
        if (actor != null && !actor.isBlank()) {
            // 按昵称或学号/工号模糊匹配；管理端只读查询，LIKE 通配符不构成写入风险
            where.append(" AND (u.display_name LIKE ? OR u.username LIKE ?)");
            String like = "%" + actor.trim() + "%";
            args.add(like);
            args.add(like);
        }
        if (from != null) {
            where.append(" AND a.created_at >= ?");
            args.add(UtcTime.toDb(from));
        }
        if (to != null) {
            where.append(" AND a.created_at <= ?");
            args.add(UtcTime.toDb(to));
        }

        Long total = jdbc.queryForObject("SELECT COUNT(*)" + fromJoin + where,
                Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(page.size());
        pageArgs.add(page.offset());
        List<AuditEntryView> items = jdbc.query("""
                SELECT a.id, a.created_at, a.action, a.actor_id, u.display_name AS actor_name,
                       a.target_type, a.target_id, a.detail
                """ + fromJoin + where + " ORDER BY a.id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new AuditEntryView(
                        rs.getLong("id"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getString("action"),
                        rs.getObject("actor_id", Long.class),
                        rs.getString("actor_name"),
                        rs.getString("target_type"),
                        rs.getString("target_id"),
                        rs.getString("detail")),
                pageArgs.toArray());
        return new PageResult<>(items, total == null ? 0 : total, page.page(), page.size());
    }
}
