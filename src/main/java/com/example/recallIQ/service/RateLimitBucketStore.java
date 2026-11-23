package com.example.recallIQ.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class RateLimitBucketStore {

    private final JdbcTemplate jdbcTemplate;

    public RateLimitBucketStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RateLimitService.LimitState consume(
            String bucketKey,
            int limit,
            long windowSeconds) {

        return jdbcTemplate.queryForObject("""
                INSERT INTO recalliq_rate_limit_bucket
                    (bucket_key, window_started_at, request_count)
                VALUES (?, CURRENT_TIMESTAMP, 1)
                ON CONFLICT (bucket_key) DO UPDATE SET
                    window_started_at = CASE
                        WHEN recalliq_rate_limit_bucket.window_started_at
                             <= CURRENT_TIMESTAMP
                                - (? * INTERVAL '1 second')
                        THEN CURRENT_TIMESTAMP
                        ELSE recalliq_rate_limit_bucket.window_started_at
                    END,
                    request_count = CASE
                        WHEN recalliq_rate_limit_bucket.window_started_at
                             <= CURRENT_TIMESTAMP
                                - (? * INTERVAL '1 second')
                        THEN 1
                        ELSE LEAST(
                            recalliq_rate_limit_bucket.request_count + 1,
                            ? + 1)
                    END
                RETURNING request_count,
                    GREATEST(
                        1,
                        CEIL(EXTRACT(EPOCH FROM (
                            window_started_at
                            + (? * INTERVAL '1 second')
                            - CURRENT_TIMESTAMP
                        )))::BIGINT
                    ) AS retry_after_seconds
                """,
                (resultSet, rowNumber) -> new RateLimitService.LimitState(
                        resultSet.getInt("request_count"),
                        resultSet.getLong("retry_after_seconds")),
                bucketKey,
                windowSeconds,
                windowSeconds,
                limit,
                windowSeconds);
    }
}
