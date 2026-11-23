package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class RateLimitServiceTests {

    @Test
    void raisesRateLimitAfterPersistingTheExcessAttempt() {

        RateLimitBucketStore store = mock(RateLimitBucketStore.class);
        RateLimitService service = new RateLimitService(store);
        when(store.consume(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(5),
                org.mockito.ArgumentMatchers.eq(900L)))
                .thenReturn(new RateLimitService.LimitState(6, 412));

        RateLimitExceededException exception = assertThrows(
                RateLimitExceededException.class,
                () -> service.consume(
                        "admin-login",
                        "192.0.2.10",
                        5,
                        Duration.ofMinutes(15)));

        assertEquals(412, exception.getRetryAfterSeconds());
        verify(store).consume(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq(5),
                org.mockito.ArgumentMatchers.eq(900L));
    }

    @Test
    void rejectsInvalidLimitConfigurationBeforeDatabaseAccess() {

        RateLimitBucketStore store = mock(RateLimitBucketStore.class);
        RateLimitService service = new RateLimitService(store);

        assertThrows(IllegalArgumentException.class,
                () -> service.consume("public-question", "workspace", 0,
                        Duration.ofHours(1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.consume("public-question", "workspace", 2,
                        Duration.ZERO));
        org.mockito.Mockito.verifyNoInteractions(store);
    }
}
