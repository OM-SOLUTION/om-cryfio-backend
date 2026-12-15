package com.omcryfio.authentication;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class PublicRequestSizeFilterTest {

    private final PublicRequestSizeFilter filter =
            new PublicRequestSizeFilter(new ObjectMapper().findAndRegisterModules());
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/auth/srp/start, 16384",
            "POST, /api/v1/auth/srp/finish, 16384",
            "POST, /api/v1/auth/refresh, 16384",
            "POST, /api/v1/registrations, 65536",
            "PUT, /api/v1/registrations/encryption-material, 65536"
    })
    void passesABodyAtTheLimitAndKeepsItReadable(String method, String path, int limit) throws Exception {
        byte[] body = body(limit);

        send(request(method, path, body));

        assertThat(chain.getRequest()).isNotNull();
        assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(body);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/auth/refresh, 16385",
            "PUT, /api/v1/registrations/encryption-material, 65537"
    })
    void refusesABodyOverTheLimit(String method, String path, int size) throws Exception {
        send(request(method, path, body(size)));

        assertTooLarge();
    }

    @ParameterizedTest
    @CsvSource({"-1", "10"})
    void refusesAnOversizedBodyEvenWhenTheDeclaredLengthIsWrong(long declaredLength) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/refresh") {
            @Override
            public long getContentLengthLong() {
                return declaredLength;
            }
        };
        request.setServletPath("/api/v1/auth/refresh");
        request.setContent(body(16385));

        send(request);

        assertTooLarge();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/auth/refresh",
            "POST, /api/v1/folders"
    })
    void doesNotLimitOtherRequests(String method, String path) throws Exception {
        send(request(method, path, body(100_000)));

        assertThat(chain.getRequest()).isNotNull();
    }

    private void assertTooLarge() throws IOException {
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentAsString()).contains("REQUEST_BODY_TOO_LARGE");
        assertThat(chain.getRequest()).isNull();
    }

    private void send(MockHttpServletRequest request) throws ServletException, IOException {
        filter.doFilter(request, response, chain);
    }

    private static MockHttpServletRequest request(String method, String path, byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setContent(body);
        return request;
    }

    private static byte[] body(int size) {
        byte[] body = new byte[size];
        java.util.Arrays.fill(body, (byte) 'a');
        return body;
    }
}
