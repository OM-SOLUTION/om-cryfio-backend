package com.omcryfio.account.registration.infrastructure;

import com.omcryfio.account.registration.application.VerificationCodeSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@Profile({"dev","test"})
public class ConsoleVerificationCodeSender implements VerificationCodeSender {
    @Override
    public void sendRegistrationCode(String email, String code, Instant expiresAt){
        log.warn("DEV EMAIL VERIFICATION: email={}, code={}, expiresAt={}", email,code,expiresAt);
    }
}
