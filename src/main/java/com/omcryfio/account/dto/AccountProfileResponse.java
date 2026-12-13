package com.omcryfio.account.dto;

import java.util.UUID;

public record AccountProfileResponse(
        UUID accountId,
        String email,
        String firstName,
        String lastName,
        String username,
        long quotaBytes,
        long usedBytes
) {}
