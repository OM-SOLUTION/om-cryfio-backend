package com.omcryfio.account.infrastructure;

import com.omcryfio.mail.EmailDeliveryException;
import com.omcryfio.mail.EmailMessage;
import com.omcryfio.mail.EmailTemplateRenderer;
import com.omcryfio.mail.ResendEmailClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class EmailVerificationCodeSenderTest {

    private final ResendEmailClient client = mock(ResendEmailClient.class);
    private final EmailTemplateRenderer renderer = new EmailTemplateRenderer();
    private final EmailVerificationCodeSender sender = new EmailVerificationCodeSender(client, renderer);

    @Test
    void fillsBothTemplatesWithTheCodeAndRoundedUpMinutes() {
        sender.sendRegistrationCode("user@example.com", "123456", Instant.now().plusSeconds(570));

        ArgumentCaptor<EmailMessage> message = ArgumentCaptor.forClass(EmailMessage.class);
        verify(client).send(message.capture());
        assertThat(message.getValue().to()).isEqualTo("user@example.com");
        assertThat(message.getValue().text())
                .contains("123456", "expires in 10 minutes")
                .doesNotContain("{{");
        assertThat(message.getValue().html()).contains("123456").doesNotContain("{{");
    }

    @Test
    void htmlValuesAreEscapedButTextValuesAreNot() {
        Map<String, String> variables = Map.of("code", "<b>", "expiresInMinutes", "1");

        assertThat(renderer.render("verification-code.html", variables)).contains("&lt;b&gt;").doesNotContain("<b>");
        assertThat(renderer.render("verification-code.txt", variables)).contains("<b>");
    }

    @Test
    void aMissingTemplateIsAnError() {
        assertThatThrownBy(() -> renderer.render("missing.txt", Map.of()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aDeliveryFailureIsNotPassedToTheCaller() {
        doThrow(new EmailDeliveryException("rejected", null)).when(client).send(any());

        assertThatCode(() -> sender.sendRegistrationCode("user@example.com", "123456", Instant.now()))
                .doesNotThrowAnyException();
    }

    @Test
    void theEmailClientRequiresAnApiKey() {
        assertThatThrownBy(() -> new ResendEmailClient(" ", "from@example.com"))
                .isInstanceOf(IllegalStateException.class);
    }
}
