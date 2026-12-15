package com.omcryfio.account.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RegistrationTokenServiceTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RegistrationTokenService service = new RegistrationTokenService(redis);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void storesOnlyAHashOfTheTokenForThirtyMinutes() {
        UUID accountId = UUID.randomUUID();

        String token = service.issue(accountId);

        ArgumentCaptor<String> key = ArgumentCaptor.forClass(String.class);
        verify(values).set(key.capture(), eq(accountId.toString()), eq(Duration.ofMinutes(30)));
        assertThat(token).hasSize(43);
        assertThat(key.getValue()).matches("registration:token:[0-9a-f]{64}").doesNotContain(token);
    }

    @Test
    void findsAndRevokesByTheSameHashedKey() {
        UUID accountId = UUID.randomUUID();
        String key = RegistrationTokenService.redisKey("token");
        when(values.get(key)).thenReturn(accountId.toString());

        assertThat(service.findAccountId("token")).contains(accountId);
        service.revoke("token");

        verify(redis).delete(key);
    }

    @Test
    void anUnknownTokenFindsNothing() {
        assertThat(service.findAccountId("unknown")).isEmpty();
    }

    @Test
    void blankTokensNeverReachRedis() {
        assertThat(service.findAccountId(null)).isEmpty();
        assertThat(service.findAccountId(" ")).isEmpty();
        service.revoke(null);
        service.revoke(" ");

        verifyNoInteractions(redis, values);
    }

    @Test
    void aCorruptStoredValueIsAnError() {
        when(values.get(anyString())).thenReturn("not-a-uuid");

        assertThatThrownBy(() -> service.findAccountId("token")).isInstanceOf(IllegalStateException.class);
    }
}
