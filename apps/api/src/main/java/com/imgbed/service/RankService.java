package com.imgbed.service;

import com.imgbed.config.AppProperties;
import com.imgbed.support.UserAgents;
import com.imgbed.web.dto.Dtos.RankItem;
import com.imgbed.web.dto.Dtos.RanksRes;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Aggregated access rankings. All grouping is pushed down into SQLite; only distinct UA groups are parsed in Java. */
@Service
@RequiredArgsConstructor
public class RankService {

    private final JdbcTemplate jdbc;
    private final AppProperties props;

    private record Window(Long start, Long end) {
        boolean isEmpty() {
            return start == null && end == null;
        }
    }

    public int retentionDays() {
        return Math.max(180, props.getAccessLog().getRetentionDays());
    }

    public RanksRes ranks(int days, int limit) {
        return ranks(days, limit, null, null);
    }

    @Transactional(readOnly = true)
    public RanksRes ranks(int days, int limit, Long from, Long to) {
        int d = days <= 0 ? 0 : Math.min(180, days); // 0 = all retained rows
        int top = Math.min(50, Math.max(1, limit));
        // Explicit from/to (epoch millis) take precedence over days, enabling hour-level and custom ranges.
        Window window = (from != null || to != null)
                ? new Window(from, to)
                : new Window(d == 0 ? null : Instant.now().minus(d, ChronoUnit.DAYS).toEpochMilli(), null);

        Long total = window.isEmpty()
                ? jdbc.queryForObject("select count(*) from access_log", Long.class)
                : jdbc.queryForObject("select count(*) from access_log" + whereClause(window), Long.class, whereArgs(window));

        List<RankItem> hosts = groupBy("host", "host is not null and host <> ''", window, top);
        List<RankItem> ips = groupBy("coalesce(nullif(ip, ''), '未知')", null, window, top);
        List<RankItem> referers = groupBy(
                "case when referer is null or referer = '' then '直接访问' else referer end", null, window, top);
        List<RankItem> images = imageRanks(window, top);

        // Group raw User-Agents in SQL first (bounded), then classify the distinct values in Java.
        List<RankItem> uaGroups = groupBy("coalesce(user_agent, '')", null, window, 800);
        Map<String, Long> browser = new LinkedHashMap<>();
        Map<String, Long> device = new LinkedHashMap<>();
        Map<String, Long> os = new LinkedHashMap<>();
        Map<String, Long> userAgent = new LinkedHashMap<>();
        for (RankItem row : uaGroups) {
            String ua = row.label();
            browser.merge(UserAgents.browser(ua), row.count(), Long::sum);
            device.merge(UserAgents.device(ua), row.count(), Long::sum);
            os.merge(UserAgents.os(ua), row.count(), Long::sum);
            userAgent.merge(ua.isBlank() ? "未知" : ua, row.count(), Long::sum);
        }

        return new RanksRes(d, retentionDays(), total == null ? 0 : total,
                hosts, ips, referers, images,
                top(browser, top), top(device, top), top(os, top), top(userAgent, top));
    }

    private static String whereClause(Window window) {
        List<String> where = new ArrayList<>();
        if (window.start() != null) {
            where.add("created_at >= ?");
        }
        if (window.end() != null) {
            where.add("created_at <= ?");
        }
        return where.isEmpty() ? "" : " where " + String.join(" and ", where);
    }

    private static Object[] whereArgs(Window window) {
        List<Object> args = new ArrayList<>();
        if (window.start() != null) {
            args.add(window.start());
        }
        if (window.end() != null) {
            args.add(window.end());
        }
        return args.toArray();
    }

    private List<RankItem> groupBy(String labelExpr, String extraWhere, Window window, int limit) {
        StringBuilder sql = new StringBuilder("select ").append(labelExpr)
                .append(", count(*) as cnt from access_log");
        List<Object> args = new ArrayList<>();
        List<String> where = new ArrayList<>();
        if (window.start() != null) {
            where.add("created_at >= ?");
            args.add(window.start());
        }
        if (window.end() != null) {
            where.add("created_at <= ?");
            args.add(window.end());
        }
        if (extraWhere != null) {
            where.add(extraWhere);
        }
        if (!where.isEmpty()) {
            sql.append(" where ").append(String.join(" and ", where));
        }
        sql.append(" group by 1 order by cnt desc limit ").append(limit);
        return jdbc.query(sql.toString(),
                (rs, n) -> new RankItem(rs.getString(1), rs.getLong(2), null), args.toArray());
    }

    private List<RankItem> imageRanks(Window window, int limit) {
        StringBuilder sql = new StringBuilder(
                "select l.image_id, count(*) as cnt, max(i.original_name) as name "
                        + "from access_log l left join image i on i.id = l.image_id");
        List<Object> args = new ArrayList<>();
        List<String> where = new ArrayList<>();
        if (window.start() != null) {
            where.add("l.created_at >= ?");
            args.add(window.start());
        }
        if (window.end() != null) {
            where.add("l.created_at <= ?");
            args.add(window.end());
        }
        if (!where.isEmpty()) {
            sql.append(" where ").append(String.join(" and ", where));
        }
        sql.append(" group by l.image_id order by cnt desc limit ").append(limit);
        return jdbc.query(sql.toString(), (rs, n) -> {
            long id = rs.getLong(1);
            String name = rs.getString(3);
            String label = name == null || name.isBlank() ? "#" + id : "#" + id + " " + name;
            return new RankItem(label, rs.getLong(2), "/i/" + id);
        }, args.toArray());
    }

    private static List<RankItem> top(Map<String, Long> counts, int limit) {
        return counts.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue).reversed())
                .limit(limit)
                .map(e -> new RankItem(e.getKey(), e.getValue(), null))
                .collect(Collectors.toList());
    }
}
