package com.omcryfio.account.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class RegistrationInviteValidator {
    private static final int MAX_INVITE_CODE_LENGTH = 64;
    private final boolean inviteOnly;
    private final byte[] inviteCode;

    public RegistrationInviteValidator(
            @Value("${omcryfio.registration.invite-only}") boolean inviteOnly,
            @Value("${omcryfio.registration.invite-code:}") String inviteCode
    ) {
        if (inviteOnly && (inviteCode == null || inviteCode.isBlank())) {
            throw new IllegalStateException("omcryfio.registration.invite-code is required when invite-only registration is enabled");
        }
        if (inviteCode != null && inviteCode.trim().length() > MAX_INVITE_CODE_LENGTH) {
            throw new IllegalStateException("omcryfio.registration.invite-code cannot exceed " + MAX_INVITE_CODE_LENGTH + " characters");
        }
        this.inviteOnly = inviteOnly;
        this.inviteCode = inviteCode == null ? new byte[0] : inviteCode.trim().getBytes(StandardCharsets.UTF_8);
    }

    public void validate(String submittedCode) {
        if (!inviteOnly) {
            return;
        }
        if (submittedCode == null || submittedCode.isBlank()) {
            throw new ApiException(ErrorCode.INVITE_CODE_INVALID);
        }
        byte[] submitted = submittedCode.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(inviteCode, submitted)) {
            throw new ApiException(ErrorCode.INVITE_CODE_INVALID);
        }
    }
}
