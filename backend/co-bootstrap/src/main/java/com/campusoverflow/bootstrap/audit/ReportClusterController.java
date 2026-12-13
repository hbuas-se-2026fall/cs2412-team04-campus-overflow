package com.campusoverflow.bootstrap.audit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 跨内容相似举报聚类：用文本 token 的 Jaccard 相似度做轻量归组，
 * 不引入向量库；只展示待处理举报，管理员仍需逐条处理。
 */
@RestController
public class ReportClusterController {

    private static final double SIMILARITY_THRESHOLD = 0.30;

    private final JdbcTemplate jdbc;

    public ReportClusterController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/admin/reports/clusters")
    public List<ClusterView> clusters(@RequestParam(defaultValue = "100") int limit) {
        int max = Math.min(200, Math.max(2, limit));
        List<Row> rows = jdbc.query("""
                SELECT id, target_type, target_id, question_id, question_title, reason,
                       content_excerpt, ai_risk_level
                FROM qa_report WHERE status = 'PENDING' ORDER BY created_at ASC LIMIT ?
                """, (rs, rowNum) -> new Row(rs.getLong("id"), rs.getString("target_type"),
                rs.getLong("target_id"), rs.getLong("question_id"), rs.getString("question_title"),
                rs.getString("reason"), rs.getString("content_excerpt"), rs.getString("ai_risk_level")), max);

        int n = rows.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        List<Set<String>> tokens = new ArrayList<>(n);
        for (Row row : rows) {
            tokens.add(tokenize(row.content()));
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                Row a = rows.get(i);
                Row b = rows.get(j);
                boolean sameTarget = a.targetType().equals(b.targetType()) && a.targetId() == b.targetId();
                if (sameTarget || jaccard(tokens.get(i), tokens.get(j)) >= SIMILARITY_THRESHOLD) {
                    union(parent, i, j);
                }
            }
        }

        Map<Integer, List<Row>> groups = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            groups.computeIfAbsent(find(parent, i), ignored -> new ArrayList<>()).add(rows.get(i));
        }
        List<ClusterView> result = new ArrayList<>();
        for (List<Row> group : groups.values()) {
            if (group.size() < 2) {
                continue;
            }
            List<Long> ids = group.stream().map(Row::id).toList();
            Set<String> titles = new LinkedHashSet<>();
            Set<String> reasons = new LinkedHashSet<>();
            String risk = "LOW";
            Map<String, Integer> frequency = new HashMap<>();
            for (Row row : group) {
                titles.add(row.questionTitle());
                reasons.add(row.reason());
                risk = maxRisk(risk, row.risk());
                for (String token : tokenize(row.content())) {
                    frequency.merge(token, 1, Integer::sum);
                }
            }
            List<String> keywords = frequency.entrySet().stream()
                    .filter(entry -> entry.getKey().length() > 1)
                    .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
                    .limit(8).map(Map.Entry::getKey).toList();
            result.add(new ClusterView(group.size(), ids, List.copyOf(titles), List.copyOf(reasons), risk,
                    keywords));
        }
        result.sort((a, b) -> Long.compare(b.reportCount(), a.reportCount()));
        return result;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[rb] = ra;
        }
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        int intersection = 0;
        for (String token : a) {
            if (b.contains(token)) {
                intersection++;
            }
        }
        int union = a.size() + b.size() - intersection;
        return union == 0 ? 0 : (double) intersection / union;
    }

    /** 中文二元字符 + 拉丁单词；只是轻量相似度，不追求语义级聚类。 */
    private static Set<String> tokenize(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null) {
            return tokens;
        }
        String value = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        StringBuilder latin = new StringBuilder();
        StringBuilder cjk = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isLetterOrDigit(c) && c < 128) {
                latin.append(c);
                flushCjk(cjk, tokens);
            } else if (isCjk(c)) {
                cjk.append(c);
                flushLatin(latin, tokens);
            } else {
                flushLatin(latin, tokens);
                flushCjk(cjk, tokens);
            }
        }
        flushLatin(latin, tokens);
        flushCjk(cjk, tokens);
        return tokens;
    }

    private static void flushLatin(StringBuilder latin, Set<String> tokens) {
        if (latin.length() >= 3) {
            tokens.add(latin.toString());
        }
        latin.setLength(0);
    }

    private static void flushCjk(StringBuilder cjk, Set<String> tokens) {
        String value = cjk.toString();
        for (int i = 0; i + 1 < value.length(); i++) {
            tokens.add(value.substring(i, i + 2));
        }
        cjk.setLength(0);
    }

    private static boolean isCjk(char c) {
        return c >= 0x4e00 && c <= 0x9fff;
    }

    private static String maxRisk(String a, String b) {
        int left = rank(a);
        int right = rank(b);
        return left >= right ? a : b;
    }

    private static int rank(String risk) {
        return switch (risk == null ? "" : risk) {
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            case "LOW" -> 1;
            default -> 0;
        };
    }

    private record Row(long id, String targetType, long targetId, long questionId, String questionTitle,
                       String reason, String content, String risk) {
    }

    public record ClusterView(long reportCount, List<Long> reportIds, List<String> questionTitles,
                              List<String> reasons, String riskLevel, List<String> keywords) {
    }
}
