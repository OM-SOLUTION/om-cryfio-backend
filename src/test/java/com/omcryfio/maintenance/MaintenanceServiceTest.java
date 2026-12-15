package com.omcryfio.maintenance;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MaintenanceServiceTest {

    private static final String RECENT_KEY = "omcryfio:maintenance:recently-active";
    private static final Duration GRACE = Duration.ofMinutes(30);

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final MaintenanceService service = new MaintenanceService(redis);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void isOffWhenTheKeyIsMissing() {
        assertThat(service.currentMessage()).isEmpty();
        assertThat(service.isActive()).isFalse();
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void usesTheStoredMessageOrTheDefaultOne() {
        maintenanceValue("Back at noon");
        assertThat(service.currentMessage()).contains("Back at noon");

        maintenanceValue("  ");
        assertThat(service.currentMessage()).contains(MaintenanceService.DEFAULT_MESSAGE);
    }

    @Test
    void remembersThatItWasOnWithoutWritingOnEveryRequest() {
        maintenanceValue("on");

        service.currentMessage();
        service.currentMessage();

        verify(values, times(1)).set(RECENT_KEY, "1", GRACE);
    }

    @Test
    void staysAvailableWhenRedisFails() {
        redisFails();

        assertThat(service.currentMessage()).isEmpty();
    }

    @Test
    void pausesCleanupForThirtyMinutesAfterStartup() {
        assertThat(service.shouldPauseUploadCleanup()).isTrue();
    }

    @Test
    void runsCleanupOnceTheServerHasBeenUpAndMaintenanceIsNotRecent() {
        startedLongAgo();

        assertThat(service.shouldPauseUploadCleanup()).isFalse();
    }

    @Test
    void pausesCleanupDuringMaintenance() {
        startedLongAgo();
        maintenanceValue("on");

        assertThat(service.shouldPauseUploadCleanup()).isTrue();
        verify(values).set(RECENT_KEY, "1", GRACE);
    }

    @Test
    void pausesCleanupShortlyAfterMaintenance() {
        startedLongAgo();
        when(redis.hasKey(RECENT_KEY)).thenReturn(true);

        assertThat(service.shouldPauseUploadCleanup()).isTrue();
    }

    @Test
    void pausesCleanupWhenRedisFails() {
        startedLongAgo();
        redisFails();

        assertThat(service.shouldPauseUploadCleanup()).isTrue();
    }

    private void startedLongAgo() {
        ReflectionTestUtils.setField(service, "startedAt", Instant.now().minus(GRACE).minusSeconds(60));
    }

    private void maintenanceValue(String value) {
        when(values.get(MaintenanceService.MAINTENANCE_KEY)).thenReturn(value);
    }

    private void redisFails() {
        when(values.get(MaintenanceService.MAINTENANCE_KEY))
                .thenThrow(new RedisConnectionFailureException("down"));
    }
}
