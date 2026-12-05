package com.cryfio.account.services;

import java.time.Instant;

public interface VerificationCodeSender {
    void sendRegistrationCode(String email, String code, Instant expiresAt);
}
