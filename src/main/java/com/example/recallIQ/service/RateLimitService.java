package com.example.recallIQ.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;

import org.springframework.stereotype.Service;

@Service
public class RateLimitService {

    private final RateLimitBucketStore bucketStore;

    public RateLimitService(RateLimitBucketStore bucketStore) {
        this.bucketStore = bucketStore;
    }

    public void consume(
            String scope,
            String identity,
            int limit,
            Duration window) {

        if (scope == null || scope.isBlank()
                || identity == null || identity.isBlank()
                || limit < 1
                || window == null || window.isZero() || window.isNegative()
                || window.toSeconds() < 1) {
            throw new IllegalArgumentException(
                    "A valid rate-limit scope, identity, limit, and window are required.");
        }

        String bucketKey = scope + ":" + hash(identity);
        LimitState state = bucketStore.consume(
                bucketKey, limit, window.toSeconds());
        if (state.requestCount() > limit) {
            throw new RateLimitExceededException(state.retryAfterSeconds());
        }
    }

    private String hash(String identity) {

        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public record LimitState(int requestCount, long retryAfterSeconds) {
    }
}
