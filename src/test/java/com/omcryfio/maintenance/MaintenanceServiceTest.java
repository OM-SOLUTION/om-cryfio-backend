package com.omcryfio.maintenance;

import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MaintenanceServiceTest {

    private static final String RECENT_KEY = "omcryfio:maintenance:recently-active";
    private static final Duration GRACE = Duration.ofMinutes(30);

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final AuditService audit = mock(AuditService.class);
    private final MaintenanceService service = new MaintenanceService(redis, audit);
    private final AdminCaller caller = new AdminCaller(
            "owner", Set.of(AdminScope.OPS_MAINTENANCE), "alice", "req-1", "203.0.113.7");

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

    @Test
    void writesTheAuditRowBeforeTurningMaintenanceOn() {
        service.enable("  Back at noon  ", caller);

        InOrder order = inOrder(audit, values);
        order.verify(audit).record(caller, AuditAction.MAINTENANCE_ENABLED, null, Map.of("message", "Back at noon"));
        order.verify(values).set(MaintenanceService.MAINTENANCE_KEY, "Back at noon");
    }

    @Test
    void storesAnEmptyMessageWhenNoneIsGiven() {
        service.enable(null, caller);

        verify(values).set(MaintenanceService.MAINTENANCE_KEY, "");
    }

    @Test
    void writesTheAuditRowBeforeTurningMaintenanceOff() {
        service.disable(caller);

        InOrder order = inOrder(audit, redis);
        order.verify(audit).record(caller, AuditAction.MAINTENANCE_DISABLED, null, Map.of());
        order.verify(redis).delete(MaintenanceService.MAINTENANCE_KEY);
    }

    @Test
    void leavesMaintenanceUnchangedWhenTheAuditRowCannotBeWritten() {
        doThrow(new IllegalStateException("no audit")).when(audit).record(any(), any(), any(), any());

        assertThatThrownBy(() -> service.enable("on", caller)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.disable(caller)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(redis, values);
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
