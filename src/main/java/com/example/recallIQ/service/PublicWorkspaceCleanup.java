package com.example.recallIQ.service;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PublicWorkspaceCleanup {

    private static final int CLEANUP_BATCH_SIZE = 100;

    private final JdbcTemplate jdbcTemplate;

    public PublicWorkspaceCleanup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Scheduled(fixedDelayString = "${recalliq.cleanup.interval-ms:900000}")
    @Transactional
    public void deleteExpiredWorkspaces() {

        jdbcTemplate.update("""
                DELETE FROM recalliq_rate_limit_bucket
                WHERE window_started_at <
                    CURRENT_TIMESTAMP - INTERVAL '24 hours'
                """);

        jdbcTemplate.update("""
                DELETE FROM recalliq_workspace_session
                WHERE workspace_id = ?
                  AND created_at <
                      CURRENT_TIMESTAMP - INTERVAL '12 hours'
                """,
                WorkspaceService.ADMIN_WORKSPACE_ID);

        List<UUID> expiredIds = jdbcTemplate.query("""
                SELECT id
                FROM recalliq_workspace
                WHERE role = 'PUBLIC'
                  AND last_activity <
                      CURRENT_TIMESTAMP - INTERVAL '24 hours'
                ORDER BY last_activity
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """,
                (resultSet, rowNumber) ->
                        resultSet.getObject("id", UUID.class),
                CLEANUP_BATCH_SIZE);

        for (UUID workspaceId : expiredIds) {
            jdbcTemplate.update("""
                    DELETE FROM vector_store
                    WHERE metadata ->> 'workspaceId' = ?
                    """,
                    workspaceId.toString());
            jdbcTemplate.update(
                    "DELETE FROM knowledge_document WHERE workspace_id = ?",
                    workspaceId);
            jdbcTemplate.update(
                    "DELETE FROM recalliq_workspace WHERE id = ?",
                    workspaceId);
        }
    }
}
