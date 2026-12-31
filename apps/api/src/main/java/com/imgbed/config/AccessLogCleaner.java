package com.imgbed.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Keeps access logs for at least 180 days while preventing unbounded SQLite growth. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccessLogCleaner {

    private final JdbcTemplate jdbc;
    private final AppProperties props;

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 30 3 * * *")
    public void purge() {
        int retention = Math.max(180, props.getAccessLog().getRetentionDays());
        long cutoff = Instant.now().minus(retention, ChronoUnit.DAYS).toEpochMilli();
        int removed = jdbc.update("delete from access_log where created_at < ?", cutoff);
        if (removed > 0) {
            log.info("[access-log] purged {} rows older than {} days", removed, retention);
        }
    }
}
