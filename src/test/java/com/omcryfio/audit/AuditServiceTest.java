package com.omcryfio.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.security.admin.AdminCaller;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditServiceTest {

    private final AuditEventRepository repository = mock(AuditEventRepository.class);
    private final AuditService service = new AuditService(repository, new ObjectMapper());

    @Test
    void writesWhoDidWhatAndFlushesAtOnce() {
        UUID target = UUID.randomUUID();
        AdminCaller caller = new AdminCaller("owner", Set.of(), "alice", "req-1", "203.0.113.7");

        service.record(caller, AuditAction.MAINTENANCE_ENABLED, target, Map.of("message", "on"));

        AuditEvent event = saved();
        assertThat(event.getKeyName()).isEqualTo("owner");
        assertThat(event.getActingUser()).isEqualTo("alice");
        assertThat(event.getAction()).isEqualTo(AuditAction.MAINTENANCE_ENABLED);
        assertThat(event.getTargetAccountId()).isEqualTo(target);
        assertThat(event.getResult()).isEqualTo(AuditResult.SUCCESS);
        assertThat(event.getDetails()).isEqualTo("{\"message\":\"on\"}");
        assertThat(event.getRequestId()).isEqualTo("req-1");
        assertThat(event.getIpAddress()).isEqualTo("203.0.113.7");
    }

    @Test
    void marksTheBackendsOwnChangesAsSystem() {
        service.recordSystem(AuditAction.MAINTENANCE_DISABLED, null, Map.of());

        AuditEvent event = saved();
        assertThat(event.getKeyName()).isEqualTo(AuditService.SYSTEM_KEY);
        assertThat(event.getActingUser()).isNull();
        assertThat(event.getDetails()).isNull();
    }

    @Test
    void deletesEventsOlderThanTheRetentionPeriod() {
        ReflectionTestUtils.setField(service, "retentionMonths", 12);
        when(repository.deleteOlderThen(any())).thenReturn(3);
        Instant before = ZonedDateTime.now(ZoneOffset.UTC).minusMonths(12).toInstant();

        assertThat(service.purgeExpired()).isEqualTo(3);

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(repository).deleteOlderThen(cutoff.capture());
        assertThat(cutoff.getValue()).isBetween(before, ZonedDateTime.now(ZoneOffset.UTC).minusMonths(12).toInstant());
    }

    private AuditEvent saved() {
        ArgumentCaptor<AuditEvent> event = ArgumentCaptor.forClass(AuditEvent.class);
        verify(repository).saveAndFlush(event.capture());
        return event.getValue();
    }
}
