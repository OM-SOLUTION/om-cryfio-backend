package com.omcryfio.authentication.srp;

import com.omcryfio.config.AuthenticationProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FakeSaltServiceTest {

    @Test
    void sameEmailAlwaysGetsTheSameSixteenByteSalt() {
        assertThat(service("secret").derive("a@example.com"))
                .hasSize(16)
                .isEqualTo(service("secret").derive("a@example.com"));
    }

    @Test
    void saltDependsOnBothEmailAndServerSecret() {
        byte[] salt = service("secret").derive("a@example.com");

        assertThat(service("secret").derive("b@example.com")).isNotEqualTo(salt);
        assertThat(service("other-secret").derive("a@example.com")).isNotEqualTo(salt);
    }

    private static FakeSaltService service(String secret) {
        AuthenticationProperties properties = new AuthenticationProperties();
        properties.setFakeSaltSecret(secret);
        return new FakeSaltService(properties);
    }
}
