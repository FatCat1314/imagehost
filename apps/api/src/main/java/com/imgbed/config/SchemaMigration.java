package com.imgbed.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SQLite has no "ADD COLUMN IF NOT EXISTS", so new columns are applied here at
 * startup in an idempotent way. schema.sql keeps the full definition for fresh
 * databases; this keeps existing deployments in sync without a migration tool.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class SchemaMigration {

    private final JdbcTemplate jdbc;
    private final AppProperties props;

    @Bean
    @Order(0)
    public ApplicationRunner migrateImageUploadColumns() {
        return args -> {
            addColumn("image", "upload_ip", "TEXT");
            addColumn("image", "upload_ip_chain", "TEXT");
            addColumn("image", "upload_ua", "TEXT");
            addColumn("image", "upload_browser", "TEXT");
            addColumn("image", "upload_os", "TEXT");
        };
    }

    /**
     * SSO binding columns. The unique index is created here (not in schema.sql) because
     * schema.sql runs before the columns exist on an already-deployed database.
     */
    @Bean
    @Order(1)
    public ApplicationRunner migrateUserSsoColumns() {
        return args -> {
            addColumn("sys_user", "sso_provider", "TEXT");
            addColumn("sys_user", "sso_subject", "TEXT");
            addColumn("sys_user", "avatar_url", "TEXT");
            jdbc.execute("create unique index if not exists uk_user_sso on sys_user (sso_provider, sso_subject)");
        };
    }

    /** Per-user preference: which link format a "copy" action produces. */
    @Bean
    @Order(2)
    public ApplicationRunner migrateUserCopyFormatColumn() {
        return args -> addColumn("sys_user", "copy_format", "TEXT NOT NULL DEFAULT 'url'");
    }

    /**
     * Promote the bootstrap "admin" account to SUPER_ADMIN (other ADMIN rows stay unchanged),
     * and record the request Host on access logs for ranking. Both are idempotent.
     */
    @Bean
    @Order(3)
    public ApplicationRunner migrateSuperAdminAndLogHost() {
        return args -> {
            addColumn("access_log", "host", "TEXT");
            int promoted = jdbc.update(
                    "update sys_user set role = 'SUPER_ADMIN' where username = ? and role = 'ADMIN'",
                    props.getBootstrap().getUsername());
            if (promoted > 0) {
                log.info("[migrate] promoted bootstrap account {} to SUPER_ADMIN",
                        props.getBootstrap().getUsername());
            }
        };
    }

    private void addColumn(String table, String column, String type) {
        Integer existing = jdbc.queryForObject(
                "select count(*) from pragma_table_info('" + table + "') where name = ?",
                Integer.class, column);
        if (existing != null && existing > 0) {
            return;
        }
        jdbc.execute("alter table " + table + " add column " + column + " " + type);
        log.info("[migrate] added column {}.{} ({})", table, column, type);
    }
}
