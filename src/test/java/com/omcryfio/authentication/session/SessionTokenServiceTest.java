package com.omcryfio.authentication.session;

import com.omcryfio.config.AuthenticationProperties;
import com.omcryfio.config.JwtConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionTokenServiceTest {

    private final SecretKey key;
    private final SessionTokenService service;
    private final JwtDecoder decoder;

    SessionTokenServiceTest() {
        AuthenticationProperties properties = new AuthenticationProperties();
        properties.setJwtSecret("A".repeat(43));
        JwtConfiguration configuration = new JwtConfiguration();
        key = configuration.jwtSecretKey(properties);
        service = new SessionTokenService(configuration.jwtEncoder(key));
        decoder = configuration.jwtDecoder(key);
    }

    @Test
    void accessTokenCarriesAccountAndSessionForFifteenMinutes() {
        UUID accountId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        Jwt jwt = decoder.decode(service.createAccessToken(accountId, sessionId, issuedAt));

        assertThat(jwt.getSubject()).isEqualTo(accountId.toString());
        assertThat(jwt.getClaimAsString("sid")).isEqualTo(sessionId.toString());
        assertThat(jwt.getIssuedAt()).isEqualTo(issuedAt);
        assertThat(jwt.getExpiresAt()).isEqualTo(issuedAt.plus(Duration.ofMinutes(15)));
    }

    @Test
    void refreshTokensAreRandomHashedAndLastSixHours() throws NoSuchAlgorithmException {
        Instant now = Instant.now();

        SessionTokenService.RefreshToken first = service.createRefreshToken(now);
        SessionTokenService.RefreshToken second = service.createRefreshToken(now);

        assertThat(first.value()).hasSize(43).isNotEqualTo(second.value());
        byte[] expectedHash = MessageDigest.getInstance("SHA-256")
                .digest(first.value().getBytes(StandardCharsets.UTF_8));
        assertThat(first.hash()).isEqualTo(expectedHash);
        assertThat(service.hashRefreshToken(first.value())).isEqualTo(expectedHash);
        assertThat(first.expiresAt()).isEqualTo(now.plus(Duration.ofHours(6)));
    }

    @Test
    void rotationKeepsTheOriginalExpiry() {
        Instant expiresAt = Instant.now().plusSeconds(120);

        assertThat(service.rotateRefreshToken(expiresAt).expiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void anExpiredSessionCannotBeRotated() {
        assertThatThrownBy(() -> service.rotateRefreshToken(Instant.now().minusSeconds(1)))
                .isInstanceOf(IllegalStateException.class);
    }
}
