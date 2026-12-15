package com.omcryfio.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LoginAttemptLimiter {
    private static final String KEY_PREFIX = "login-failures:email:";
    private static final long MAX_FAILED_ATTEMPTS = 5;
    private static final Duration FAILURE_WINDOW = Duration.ofMinutes(15);
    private static final DefaultRedisScript<Long> INCREMENT_SCRIPT = new DefaultRedisScript<>("""
            local count = redis.call('INCR',KEYS[1])
            if count == 1 then
                redis.call('EXPIRE',KEYS[1],ARGV[1])

            end
            return count
            """, Long.class);
    private final StringRedisTemplate redisTemplate;
    public boolean isBlocked(String normalizedEmail){
        String count = redisTemplate.opsForValue().get(redisKey(normalizedEmail));
        return count != null && Long.parseLong(count) >= MAX_FAILED_ATTEMPTS;
    }

    public void recordFailure(String normalizedEmail){
        redisTemplate.execute(
                INCREMENT_SCRIPT,
                List.of(redisKey(normalizedEmail)),
                Long.toString(FAILURE_WINDOW.toSeconds())
        );
    }

    public void reset(String normalizeEmail){
        redisTemplate.delete(redisKey(normalizeEmail));
    }
    private static String redisKey(String normalizeEmail){
        return KEY_PREFIX + sha256(normalizeEmail);
    }

    private static String sha256(String value){
        try{
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 must be available in the Java runtime", exception);
        }
    }
}
