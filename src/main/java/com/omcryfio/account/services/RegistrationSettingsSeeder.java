package com.omcryfio.account.services;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RegistrationSettingsSeeder implements SmartInitializingSingleton {
    private final RegistrationSettingsService registrationSettingsService;
    private final boolean inviteOnly;
    private final String inviteCode;

    public RegistrationSettingsSeeder(
            RegistrationSettingsService registrationSettingsService,
            @Value("${omcryfio.registration.invite-only}") boolean inviteOnly,
            @Value("${omcryfio.registration.invite-code:}") String inviteCode
    ) {
        this.registrationSettingsService = registrationSettingsService;
        this.inviteOnly = inviteOnly;
        this.inviteCode = inviteCode;
    }

    @Override
    public void afterSingletonsInstantiated() {
        registrationSettingsService.seedIfMissing(inviteOnly, inviteCode);
    }
}
