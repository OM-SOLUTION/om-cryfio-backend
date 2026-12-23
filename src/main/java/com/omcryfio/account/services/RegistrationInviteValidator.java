package com.omcryfio.account.services;

import com.omcryfio.account.domain.RegistrationSettings;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
@RequiredArgsConstructor
public class RegistrationInviteValidator {
    private final RegistrationSettingsService registrationSettingsService;


    public void validate(String submittedCode) {
        RegistrationSettings settings = registrationSettingsService.current();
        switch (settings.getMode()) {
            case OPEN -> {
            }
            case CLOSED -> throw new ApiException(ErrorCode.REGISTRATION_CLOSED);
            case INVITE_ONLY -> {
                if (submittedCode == null || submittedCode.isBlank()) {
                    throw new ApiException(ErrorCode.INVITE_CODE_INVALID);
                }
                byte[] expected = settings.getInviteCode().getBytes(StandardCharsets.UTF_8);
                byte[] submitted = submittedCode.trim().getBytes(StandardCharsets.UTF_8);
                if (!MessageDigest.isEqual(expected, submitted)) {
                    throw new ApiException(ErrorCode.INVITE_CODE_INVALID);
                }
            }
        }
    }
}
