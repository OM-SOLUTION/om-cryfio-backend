package com.omcryfio.authentication.srp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SrpLoginChallengeServiceTest {

    private final InMemoryRedis redis = new InMemoryRedis();
    private final SrpLoginChallengeService service = new SrpLoginChallengeService(redis.template, new ObjectMapper());

    @Test
    void storesTheChallengeForFiveMinutesUnderAHashedKey() {
        String challengeId = create(UUID.randomUUID());

        assertThat(redis.ttls.values()).containsExactly(Duration.ofMinutes(5));
        assertThat(redis.values.keySet()).singleElement().asString()
                .startsWith("srp:login-challenge:")
                .doesNotContain(challengeId);
    }

    @Test
    void canBeConsumedOnlyOnce() {
        UUID accountId = UUID.randomUUID();
        String challengeId = create(accountId);

        assertThat(service.consume(challengeId)).hasValueSatisfying(challenge -> {
            assertThat(challenge.accountId()).isEqualTo(accountId);
            assertThat(challenge.normalizedEmail()).isEqualTo("a@example.com");
            assertThat(challenge.clientPublicValue()).isEqualTo("AQ");
            assertThat(challenge.serverPrivateValue()).isEqualTo("Ag");
            assertThat(challenge.serverPublicValue()).isEqualTo("Aw");
        });
        assertThat(service.consume(challengeId)).isEmpty();
    }

    @Test
    void unknownOrBlankIdsReturnNothing() {
        assertThat(service.consume("unknown")).isEmpty();
        assertThat(service.consume(null)).isEmpty();
        assertThat(service.consume(" ")).isEmpty();
    }

    private String create(UUID accountId) {
        return service.create(accountId, "a@example.com", new byte[]{1}, new byte[]{2}, new byte[]{3});
    }
}
