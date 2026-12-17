package com.omcryfio.account.services;

import java.time.Instant;

public interface VerificationCodeSender {
    void sendRegistrationCode(String email, String code, Instant expiresAt);
    void sendAccountDeletionCode(String email,String code,Instant expiresAt);
}
