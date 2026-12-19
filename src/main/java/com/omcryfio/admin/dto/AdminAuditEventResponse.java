package com.omcryfio.admin.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditEvent;
import com.omcryfio.audit.AuditResult;

import java.time.Instant;
import java.util.UUID;

public record AdminAuditEventResponse(
    UUID id,
    Instant occurredAt,
    String keyName,
    String actingUser,
    AuditAction action,
    UUID targetAccountId,
    AuditResult result,
    @JsonRawValue String details,
    String requestId,
    String ipAddress
) {
    public static AdminAuditEventResponse from(AuditEvent event){
        return new AdminAuditEventResponse(
                event.getId(),
                event.getOccurredAt(),
                event.getKeyName(),
                event.getActingUser(),
                event.getAction(),
                event.getTargetAccountId(),
                event.getResult(),
                event.getDetails(),
                event.getRequestId(),
                event.getIpAddress()
        );
    }
}
