package com.omcryfio.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RegistrationRateLimiter {
    private static final long MAX_REQUESTS = 10;
    private static final long WINDOW_SECONDS = 60;

    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
                    local count = redis.call('INCR', KEYS[1])
                    if count == 1 then
                        redis.call('EXPIRE', KEYS[1], ARGV[1])
                    end
                    return count
                    """, Long.class);
    private final StringRedisTemplate redisTemplate;
    public boolean allow(String remoteAddress){
        String key = "rate-limit:registration:ip:" + remoteAddress;
        Long count = redisTemplate.execute(
                INCREMENT_SCRIPT,
                List.of(key),
                Long.toString(WINDOW_SECONDS)
        );
        if(count == null){
            throw new IllegalStateException("Rate limiter returned no result");
        }
        return count <= MAX_REQUESTS;
    }
}
