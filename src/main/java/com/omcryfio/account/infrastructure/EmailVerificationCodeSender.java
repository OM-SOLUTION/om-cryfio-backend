package com.omcryfio.account.infrastructure;

import com.omcryfio.account.services.VerificationCodeSender;
import com.omcryfio.mail.EmailDeliveryException;
import com.omcryfio.mail.EmailMessage;
import com.omcryfio.mail.EmailTemplateRenderer;
import com.omcryfio.mail.ResendEmailClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "omcryfio.mail.resend-enabled", havingValue = "true")
public class EmailVerificationCodeSender implements VerificationCodeSender {
    private static final String SUBJECT = "Your OM-Cryfio verification code";
    private static final String DELETION_SUBJECT = "Confirm your OM-Cryfio account deletion";

    private final ResendEmailClient resendEmailClient;
    private final EmailTemplateRenderer emailTemplateRenderer;

    @Async
    @Override
    public void sendRegistrationCode(String email, String code, Instant expiresAt) {
        send(email,SUBJECT,"verification-code",code,expiresAt);
    }

    @Async
    @Override
    public void sendAccountDeletionCode(String email,String code,Instant expiresAt){
        send(email,DELETION_SUBJECT,"account-deletion-code",code,expiresAt);
    }

    private void send(String email,String subject,String template,String code,Instant expiresAt){
        long secondsLeft = Math.max(0,Duration.between(Instant.now(),expiresAt).toSeconds());
        String expiresInMinutes = Long.toString(Math.max(1,(secondsLeft + 59) / 60));
        Map<String,String> variables = Map.of("code",code,"expiresInMinutes",expiresInMinutes);
        EmailMessage message = new EmailMessage(
                email,
                subject,
                emailTemplateRenderer.render(template + ".html", variables),
                emailTemplateRenderer.render(template + ".txt", variables)
        );
        try{
            resendEmailClient.send(message);
        }catch (EmailDeliveryException exception){
            log.error("Could not send {} email", template, exception);
        }
    }
}
