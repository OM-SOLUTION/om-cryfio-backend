package com.omcryfio.admin.dto;

import com.omcryfio.account.domain.RegistrationSettings;
import com.omcryfio.account.domain.enums.RegistrationMode;

import java.time.Instant;

public record AdminRegistrationSettingsResponse(
        RegistrationMode mode,
        String inviteCode,
        Instant updatedAt
) {
    public static AdminRegistrationSettingsResponse from(RegistrationSettings settings) {
        return new AdminRegistrationSettingsResponse(
                settings.getMode(),
                settings.getInviteCode(),
                settings.getUpdatedAt()
        );
    }
}
