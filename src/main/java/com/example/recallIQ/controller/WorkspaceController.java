package com.example.recallIQ.controller;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.recallIQ.service.Workspace;
import com.example.recallIQ.service.WorkspaceService;

@RestController
@RequestMapping("/api")
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final JdbcTemplate jdbcTemplate;

    public WorkspaceController(
            WorkspaceService workspaceService,
            JdbcTemplate jdbcTemplate) {

        this.workspaceService = workspaceService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public record AdminLoginRequest(
            @NotBlank String username,
            @NotBlank String password) {
    }

    public record SessionResponse(
            String role,
            long documentCount,
            Integer maxFiles,
            long maxFileSizeBytes,
            int expiresAfterHours) {
    }

    @GetMapping("/session")
    public SessionResponse session(
            HttpServletRequest request,
            HttpServletResponse response) {

        Workspace workspace = workspaceService.resolve(request, response);
        long documentCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM knowledge_document WHERE workspace_id = ?
                """,
                Long.class,
                workspace.id());
        Integer maxFiles = workspace.role() == Workspace.Role.PUBLIC
                ? WorkspaceService.PUBLIC_MAX_FILES
                : null;
        return new SessionResponse(
                workspace.role().name(),
                documentCount,
                maxFiles,
                WorkspaceService.MAX_FILE_SIZE_BYTES,
                workspace.role() == Workspace.Role.PUBLIC ? 24 : 0);
    }

    @PostMapping("/admin/login")
    public Map<String, String> login(
            @Valid @RequestBody AdminLoginRequest login,
            HttpServletRequest request,
            HttpServletResponse response) {

        Workspace workspace = workspaceService.login(
                login.username(), login.password(), request, response);
        return Map.of("role", workspace.role().name());
    }

    @PostMapping("/admin/logout")
    public Map<String, String> logout(
            HttpServletRequest request,
            HttpServletResponse response) {

        Workspace workspace = workspaceService.logout(request, response);
        return Map.of("role", workspace.role().name());
    }
}
