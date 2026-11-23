package com.example.recallIQ.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WorkspaceService {

    public static final UUID ADMIN_WORKSPACE_ID =
            UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final int PUBLIC_MAX_FILES = 3;
    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;
    public static final Duration PUBLIC_RETENTION = Duration.ofHours(24);
    public static final Duration ADMIN_SESSION_RETENTION = Duration.ofHours(12);
    public static final int ADMIN_LOGIN_ATTEMPT_LIMIT = 5;
    public static final Duration ADMIN_LOGIN_WINDOW = Duration.ofMinutes(15);
    public static final int PUBLIC_SESSION_CREATION_LIMIT = 20;
    public static final Duration PUBLIC_SESSION_CREATION_WINDOW =
            Duration.ofHours(1);
    public static final String COOKIE_NAME = "recalliq_session";

    private final JdbcTemplate jdbcTemplate;
    private final String adminUsername;
    private final String adminPassword;
    private final RateLimitService rateLimitService;
    private final SecureRandom secureRandom = new SecureRandom();

    public WorkspaceService(
            JdbcTemplate jdbcTemplate,
            RateLimitService rateLimitService,
            @Value("${recalliq.admin.username:}") String adminUsername,
            @Value("${recalliq.admin.password:}") String adminPassword) {

        this.jdbcTemplate = jdbcTemplate;
        this.rateLimitService = rateLimitService;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    @Transactional
    public Workspace resolve(
            HttpServletRequest request,
            HttpServletResponse response) {

        String token = readCookie(request);
        if (token != null) {
            List<Workspace> workspaces = jdbcTemplate.query("""
                    SELECT w.id, w.role
                    FROM recalliq_workspace_session s
                    JOIN recalliq_workspace w ON w.id = s.workspace_id
                    WHERE s.token_hash = ?
                    """,
                    (resultSet, rowNumber) -> new Workspace(
                            resultSet.getObject("id", UUID.class),
                            Workspace.Role.valueOf(resultSet.getString("role"))),
                    hashToken(token));
            if (!workspaces.isEmpty()) {
                Workspace workspace = workspaces.get(0);
                int updated = jdbcTemplate.update("""
                        UPDATE recalliq_workspace
                        SET last_activity = CURRENT_TIMESTAMP
                        FROM recalliq_workspace_session s
                        WHERE recalliq_workspace.id = ?
                          AND s.workspace_id = recalliq_workspace.id
                          AND s.token_hash = ?
                          AND (
                              (recalliq_workspace.role = 'ADMIN'
                               AND s.created_at >=
                                   CURRENT_TIMESTAMP - INTERVAL '12 hours')
                              OR
                              (recalliq_workspace.role = 'PUBLIC'
                               AND recalliq_workspace.last_activity >=
                                   CURRENT_TIMESTAMP - INTERVAL '24 hours')
                          )
                        """,
                        workspace.id(),
                        hashToken(token));
                if (updated == 1) {
                    setCookie(response, request, token,
                            workspace.role() == Workspace.Role.PUBLIC);
                    return workspace;
                }
            }
        }

        return createPublicWorkspace(request, response);
    }

    @Transactional
    public Workspace login(
            String username,
            String password,
            HttpServletRequest request,
            HttpServletResponse response) {

        rateLimitService.consume(
                "admin-login",
                clientIdentity(request),
                ADMIN_LOGIN_ATTEMPT_LIMIT,
                ADMIN_LOGIN_WINDOW);

        if (adminUsername.isBlank() || adminPassword.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Admin sign-in is not configured on this server.");
        }

        if (!constantTimeEquals(adminUsername, username)
                || !constantTimeEquals(adminPassword, password)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Invalid admin username or password.");
        }

        String token = newToken();
        jdbcTemplate.update("""
                INSERT INTO recalliq_workspace_session (token_hash, workspace_id)
                VALUES (?, ?)
                """,
                hashToken(token),
                ADMIN_WORKSPACE_ID);
        setCookie(response, request, token, false);
        return new Workspace(ADMIN_WORKSPACE_ID, Workspace.Role.ADMIN);
    }

    @Transactional
    public Workspace logout(
            HttpServletRequest request,
            HttpServletResponse response) {

        String token = readCookie(request);
        if (token == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Admin sign-in is required to log out.");
        }

        List<String> roles = jdbcTemplate.queryForList("""
                SELECT w.role
                FROM recalliq_workspace_session s
                JOIN recalliq_workspace w ON w.id = s.workspace_id
                WHERE s.token_hash = ?
                """,
                String.class,
                hashToken(token));
        if (roles.isEmpty() || !"ADMIN".equals(roles.get(0))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Admin sign-in is required to log out.");
        }

        jdbcTemplate.update(
                "DELETE FROM recalliq_workspace_session WHERE token_hash = ?",
                hashToken(token));
        return createPublicWorkspace(request, response);
    }

    private Workspace createPublicWorkspace(
            HttpServletRequest request,
            HttpServletResponse response) {

        rateLimitService.consume(
                "public-session-creation",
                clientIdentity(request),
                PUBLIC_SESSION_CREATION_LIMIT,
                PUBLIC_SESSION_CREATION_WINDOW);

        UUID workspaceId = UUID.randomUUID();
        String token = newToken();
        jdbcTemplate.update("""
                INSERT INTO recalliq_workspace (id, role, last_activity)
                VALUES (?, 'PUBLIC', CURRENT_TIMESTAMP)
                """,
                workspaceId);
        jdbcTemplate.update("""
                INSERT INTO recalliq_workspace_session (token_hash, workspace_id)
                VALUES (?, ?)
                """,
                hashToken(token),
                workspaceId);
        setCookie(response, request, token, true);
        return new Workspace(workspaceId, Workspace.Role.PUBLIC);
    }

    private String readCookie(HttpServletRequest request) {

        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    public String clientIdentity(HttpServletRequest request) {

        String remoteAddress = request.getRemoteAddr();
        return remoteAddress == null || remoteAddress.isBlank()
                ? "unknown-client"
                : remoteAddress;
    }

    private void setCookie(
            HttpServletResponse response,
            HttpServletRequest request,
            String token,
            boolean refreshable) {

        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie
                .from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .path("/");
        if (refreshable) {
            builder.maxAge(PUBLIC_RETENTION);
        }
        response.addHeader("Set-Cookie", builder.build().toString());
    }

    private String newToken() {

        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashToken(String token) {

        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private boolean constantTimeEquals(String expected, String supplied) {

        if (supplied == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8));
    }
}
