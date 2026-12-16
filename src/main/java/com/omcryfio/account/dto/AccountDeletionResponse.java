package com.omcryfio.account.dto;

import java.time.Instant;

public record AccountDeletionResponse(
   Instant purgeScheduledAt
) {}
