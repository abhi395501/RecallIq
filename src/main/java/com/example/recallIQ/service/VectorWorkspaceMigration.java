package com.example.recallIQ.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class VectorWorkspaceMigration implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public VectorWorkspaceMigration(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {

        jdbcTemplate.update("""
                UPDATE vector_store
                SET metadata = (
                    COALESCE(metadata::jsonb, '{}'::jsonb)
                    || jsonb_build_object('workspaceId', ?)
                )::json
                WHERE NOT jsonb_exists(
                    COALESCE(metadata::jsonb, '{}'::jsonb), 'workspaceId')
                """,
                WorkspaceService.ADMIN_WORKSPACE_ID.toString());
    }
}
