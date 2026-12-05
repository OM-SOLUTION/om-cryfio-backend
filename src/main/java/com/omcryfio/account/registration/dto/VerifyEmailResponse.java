package com.omcryfio.account.registration.dto;

import com.omcryfio.account.domain.enums.AccountStatus;

import java.util.UUID;

public record VerifyEmailResponse(
        UUID accountId,
        String email,
        AccountStatus status,
        String registrationToken
){}
