package com.omcryfio.account.registration.dto;

import com.omcryfio.account.domain.enums.AccountStatus;

import java.time.Instant;
import java.util.UUID;

public record CompleteRegistrationResponse(
        UUID accountId,
        AccountStatus status,
        Instant activatedAt
) {}
