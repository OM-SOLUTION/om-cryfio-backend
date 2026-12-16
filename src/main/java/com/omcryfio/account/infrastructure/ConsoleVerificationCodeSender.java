package com.omcryfio.account.infrastructure;

import com.omcryfio.account.services.VerificationCodeSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Slf4j
@Component
@Profile({"dev", "test"})
@ConditionalOnProperty(name = "omcryfio.mail.resend-enabled", havingValue = "false", matchIfMissing = true)
public class ConsoleVerificationCodeSender implements VerificationCodeSender {
    @Override
    public void sendRegistrationCode(String email, String code, Instant expiresAt) {
        log.warn("DEV EMAIL VERIFICATION: email={}, code={}, expiresAt={}", email, code, expiresAt);
    }
    @Override
    public void sendAccountDeletionCode(String email,String code,Instant expiresAt){
        log.warn("DEV ACCOUNT DELETION: email={}, code={}, expiresAt={}", email, code, expiresAt);
    }
}
