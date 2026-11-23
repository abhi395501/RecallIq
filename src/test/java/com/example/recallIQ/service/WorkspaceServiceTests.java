package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

class WorkspaceServiceTests {

    @Test
    void publicSessionCannotUseAdminLogoutToResetItsFileLimit() {

        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        RateLimitService rateLimitService = mock(RateLimitService.class);
        WorkspaceService workspaceService =
                new WorkspaceService(
                        jdbcTemplate, rateLimitService, "admin", "secret");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(
                WorkspaceService.COOKIE_NAME, "public-session-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(jdbcTemplate.queryForList(
                anyString(), eq(String.class), anyString()))
                .thenReturn(List.of("PUBLIC"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> workspaceService.logout(request, response));

        assertEquals(401, exception.getStatusCode().value());
        verify(jdbcTemplate).queryForList(
                anyString(), eq(String.class), anyString());
        verifyNoMoreInteractions(jdbcTemplate);
    }
}
