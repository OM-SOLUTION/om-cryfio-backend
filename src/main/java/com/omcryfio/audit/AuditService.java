package com.omcryfio.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.security.admin.AdminCaller;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {
    public static final String SYSTEM_KEY = "SYSTEM";
    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;
    @Value("${omcryfio.admin.audit-retention-months:12}")
    private int retentionMonths;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AdminCaller caller, AuditAction action, UUID targetAccountId, Map<String, ?> details) {
        auditEventRepository.saveAndFlush(AuditEvent.create(
                caller.keyName(),
                caller.actingUser(),
                action, targetAccountId,
                AuditResult.SUCCESS,
                toJson(details),
                caller.requestId(),
                caller.ipAddress()
        ));
    }

    /**
     * For changes the backend makes on its own (e.g. automatic suspension in v0.2.1).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSystem(AuditAction action, UUID targetAccountId, Map<String, ?> details) {
        auditEventRepository.saveAndFlush(
                AuditEvent.create(
                        SYSTEM_KEY,
                        null,
                        action,
                        targetAccountId,
                        AuditResult.SUCCESS,
                        toJson(details),
                        null,
                        null
                )
        );
    }

    @Transactional
    public int purgeExpired() {
        Instant cutoff = ZonedDateTime.now(ZoneOffset.UTC).minusMonths(retentionMonths).toInstant();
        return auditEventRepository.deleteOlderThen(cutoff);
    }

    private String toJson(Map<String, ?> details) {
        if (details == null || details.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(details);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize audit details", exception);
        }
    }
}
