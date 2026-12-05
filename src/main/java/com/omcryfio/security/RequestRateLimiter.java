package com.omcryfio.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RequestRateLimiter {
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
                    local count = redis.call('INCR', KEYS[1])
                    if count == 1 then
                        redis.call('EXPIRE', KEYS[1], ARGV[1])
                    end
                    return count
                    """, Long.class);
    private final StringRedisTemplate redisTemplate;

    public boolean allow(String category, String remoteAddress, long maxRequests, long windowSeconds){
        String key = "rate-limit:" + category + ":ip:" + remoteAddress;
        Long count = redisTemplate.execute(
                INCREMENT_SCRIPT,
                List.of(key),
                Long.toString(windowSeconds)
        );
        if(count == null){
            throw new IllegalStateException("Rate limiter returned no result");
        }
        return count <= maxRequests;
    }
}
