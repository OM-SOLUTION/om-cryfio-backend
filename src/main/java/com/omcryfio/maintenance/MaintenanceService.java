package com.omcryfio.maintenance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaintenanceService {
    public static final String MAINTENANCE_KEY = "omcryfio:maintenance";
    public static final String DEFAULT_MESSAGE = "The application is under maintenance. Please try again later.";
    private static final String RECENTLY_ACTIVE_KEY = "omcryfio:maintenance:recently-active";
    private static final Duration UPLOAD_RESUME_GRACE = Duration.ofMinutes(30);
    private final StringRedisTemplate redisTemplate;

    /**
     * Returns the maintenance message when maintenance is on, or empty when it is off.
     * Fails open: if Redis cannot be read, the service is treated as available.
     */
    public Optional<String> currentMessage(){
        try{
            String value = redisTemplate.opsForValue().get(MAINTENANCE_KEY);
            if(value == null){
                return Optional.empty();
            }
            return Optional.of(value.isBlank() ? DEFAULT_MESSAGE : value);
        } catch (DataAccessException exception) {
            log.warn("Could not read maintenance state; treating the service as available");
            return Optional.empty();
        }
    }
    public boolean isActive(){
        return currentMessage().isPresent();
    }
    /**
     * True during maintenance and for 30 minutes after it ends, so clients can resume
     * pending uploads before they are cleaned up.
     */
    public boolean isActiveOrRecentlyEnded(){
        try{
            if(isActive()){
                redisTemplate.opsForValue().set(RECENTLY_ACTIVE_KEY,"1",UPLOAD_RESUME_GRACE);
                return true;
            }
            return Boolean.TRUE.equals(redisTemplate.hasKey(RECENTLY_ACTIVE_KEY));
        }catch (DataAccessException exception){
            log.warn("Could not read maintenance state for scheduled work");
            return false;
        }
    }


}
