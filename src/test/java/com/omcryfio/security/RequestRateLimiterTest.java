package com.omcryfio.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RequestRateLimiterTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RequestRateLimiter limiter = new RequestRateLimiter(redis);

    @ParameterizedTest
    @CsvSource({"1, true", "10, true", "11, false"})
    void allowsRequestsUpToTheLimit(long count, boolean allowed) {
        redisReturns(count);

        assertThat(limiter.allow("auth-start", "203.0.113.7", 10, 60)).isEqualTo(allowed);
    }

    @Test
    void aMissingResultIsAnError() {
        redisReturns(null);

        assertThatThrownBy(() -> limiter.allow("auth-start", "203.0.113.7", 10, 60))
                .isInstanceOf(IllegalStateException.class);
    }

    private void redisReturns(Long count) {
        when(redis.execute(
                org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                eq(List.of("rate-limit:auth-start:ip:203.0.113.7")),
                eq("60"))).thenReturn(count);
    }
}
