package com.omcryfio.maintenance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaintenanceService {
    public static final String MAINTENANCE_KEY = "omcryfio:maintenance";
    public static final String DEFAULT_MESSAGE = "The application is under maintenance. Please try again later.";
    private static final String RECENTLY_ACTIVE_KEY = "omcryfio:maintenance:recently-active";
    private static final Duration UPLOAD_RESUME_GRACE = Duration.ofMinutes(30);
    private static final Duration MARK_INTERVAL = Duration.ofMinutes(1);

    private final StringRedisTemplate redisTemplate;
    private final Instant startedAt = Instant.now();
    private volatile Instant lastMarkedAt = Instant.EPOCH;

    /**
     * Returns the maintenance message when maintenance is on, or empty when it is off.
     * Fails open: if Redis cannot be read, requests are treated as allowed.
     */
    public Optional<String> currentMessage() {
        try {
            String value = redisTemplate.opsForValue().get(MAINTENANCE_KEY);
            if (value == null) {
                return Optional.empty();
            }
            markRecentlyActive();
            return Optional.of(value.isBlank() ? DEFAULT_MESSAGE : value);
        } catch (DataAccessException exception) {
            log.warn("Could not read maintenance state; treating the service as available");
            return Optional.empty();
        }
    }

    public boolean isActive() {
        return currentMessage().isPresent();
    }

    /**
     * Upload cleanup must wait while maintenance is on, for 30 minutes after it was last seen,
     * and for 30 minutes after this server started, because clients could not send heartbeats
     * while the backend was down. Fails closed: if Redis cannot be read, cleanup waits.
     */
    public boolean shouldPauseUploadCleanup() {
        if (Instant.now().isBefore(startedAt.plus(UPLOAD_RESUME_GRACE))) {
            return true;
        }
        try {
            if (redisTemplate.opsForValue().get(MAINTENANCE_KEY) != null) {
                redisTemplate.opsForValue().set(RECENTLY_ACTIVE_KEY, "1", UPLOAD_RESUME_GRACE);
                return true;
            }
            return Boolean.TRUE.equals(redisTemplate.hasKey(RECENTLY_ACTIVE_KEY));
        } catch (DataAccessException exception) {
            log.warn("Could not read maintenance state; pausing upload cleanup");
            return true;
        }
    }

    public void enable(String message){
        redisTemplate.opsForValue().set(MAINTENANCE_KEY,message == null ? "" : message.trim());
    }

    public void disable(){
        redisTemplate.delete(MAINTENANCE_KEY);
    }

    private void markRecentlyActive() {
        Instant now = Instant.now();
        if (now.isBefore(lastMarkedAt.plus(MARK_INTERVAL))) {
            return;
        }
        lastMarkedAt = now;
        redisTemplate.opsForValue().set(RECENTLY_ACTIVE_KEY, "1", UPLOAD_RESUME_GRACE);
    }
}
