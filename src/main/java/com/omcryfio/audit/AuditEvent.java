package com.omcryfio.audit;


import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Immutable
@Table(name = "audit_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEvent {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "key_name", nullable = false, length = 32)
    private String keyName;

    @Column(name = "acting_user", length = 128)
    private String actingUser;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 64)
    private AuditAction action;

    @Column(name = "target_account_id")
    private UUID targetAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 16)
    private AuditResult result;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details", columnDefinition = "jsonb")
    private String details;

    @Column(name = "request_id", length = 64)
    private String requestId;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    public static AuditEvent create(
            String keyName,
            String actingUser,
            AuditAction action,
            UUID targetAccountId,
            AuditResult result,
            String details,
            String requestId,
            String ipAddress
    ) {
        AuditEvent event = new AuditEvent();
        event.id = UUID.randomUUID();
        event.occurredAt = Instant.now();
        event.keyName = keyName;
        event.actingUser = actingUser;
        event.action = action;
        event.targetAccountId = targetAccountId;
        event.result = result;
        event.details = details;
        event.requestId = requestId;
        event.ipAddress = ipAddress;
        return event;
    }
}
