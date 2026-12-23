package com.omcryfio.account.services;

import com.omcryfio.account.domain.RegistrationSettings;
import com.omcryfio.account.domain.enums.RegistrationMode;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

/** Builds the settings row, which production code only ever loads from the database. */
public final class RegistrationSettingsFixture {

    private RegistrationSettingsFixture() {
    }

    public static RegistrationSettings settings(RegistrationMode mode, String inviteCode) {
        RegistrationSettings settings = BeanUtils.instantiateClass(RegistrationSettings.class);
        ReflectionTestUtils.setField(settings, "id", RegistrationSettings.SINGLETON_ID);
        ReflectionTestUtils.setField(settings, "mode", mode);
        ReflectionTestUtils.setField(settings, "inviteCode", inviteCode);
        return settings;
    }
}
