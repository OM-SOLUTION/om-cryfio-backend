package com.omcryfio.account.services;

import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Base64ValueDecoderTest {

    // The bytes FB FF encode to characters that differ between the two alphabets.
    private static final byte[] BYTES = {(byte) 0xFB, (byte) 0xFF};

    @ParameterizedTest
    @ValueSource(strings = {"+/8=", "+/8", "-_8=", "-_8"})
    void acceptsBothAlphabetsWithOrWithoutPadding(String value) {
        assertThat(Base64ValueDecoder.decode(value, "field")).isEqualTo(BYTES);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void rejectsMissingValue(String value) {
        assertInvalid(() -> Base64ValueDecoder.decode(value, "field"), "field is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"A", "AAAAA", "@@@@", "AA=A"})
    void rejectsMalformedValue(String value) {
        assertInvalid(() -> Base64ValueDecoder.decode(value, "field"), "field must be valid Base64 or Base64URL");
    }

    @Test
    void decodeExactlyEnforcesTheLength() {
        assertThat(Base64ValueDecoder.decodeExactly("-_8", "field", 2)).isEqualTo(BYTES);
        assertInvalid(() -> Base64ValueDecoder.decodeExactly("-_8", "field", 1), "field must contain exactly 1 bytes");
        assertInvalid(() -> Base64ValueDecoder.decodeExactly("-_8", "field", 3), "field must contain exactly 3 bytes");
    }

    @Test
    void decodeAtLeastEnforcesTheMinimum() {
        assertThat(Base64ValueDecoder.decodeAtLeast("-_8", "field", 2)).isEqualTo(BYTES);
        assertInvalid(() -> Base64ValueDecoder.decodeAtLeast("-_8", "field", 3), "field must contain at least 3 bytes");
    }

    private static void assertInvalid(ThrowingCallable call, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST))
                .hasMessage(message);
    }
}
