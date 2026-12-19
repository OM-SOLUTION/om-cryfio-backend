package com.omcryfio.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RateLimitFilterTest {

    private static final String ADDRESS = "203.0.113.7";

    private final RequestRateLimiter limiter = mock(RequestRateLimiter.class);
    private final RateLimitFilter filter = new RateLimitFilter(limiter, new ObjectMapper().findAndRegisterModules());
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @ParameterizedTest
    @CsvSource({
            "/api/v1/registrations, registration, 10",
            "/api/v1/registrations/abc/email-verification, registration, 10",
            "/api/v1/auth/srp/start, auth-start, 10",
            "/api/v1/auth/srp/finish, auth-finish, 20",
            "/api/v1/auth/refresh, auth-refresh, 30"
    })
    void appliesTheLimitOfEachPublicEndpoint(String path, String category, long maxRequests) throws Exception {
        when(limiter.allow(category, ADDRESS, maxRequests, 60)).thenReturn(true);

        send("POST", path);

        verify(limiter).allow(category, ADDRESS, maxRequests, 60);
        assertThat(chain.getRequest()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/admin/maintenance",
            "POST, /api/v1/admin/maintenance",
            "DELETE, /api/v1/admin/maintenance",
            "PUT, /api/v1/admin/registration/mode"
    })
    void limitsEveryMethodOnAdminPaths(String method, String path) throws Exception {
        when(limiter.allow("admin", ADDRESS, 120, 60)).thenReturn(true);

        send(method, path);

        verify(limiter).allow("admin", ADDRESS, 120, 60);
        assertThat(chain.getRequest()).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/auth/srp/start",
            "POST, /api/v1/folders",
            "POST, /api/v1/registrations-other"
    })
    void leavesOtherRequestsAlone(String method, String path) throws Exception {
        send(method, path);

        assertThat(chain.getRequest()).isNotNull();
        verifyNoInteractions(limiter);
    }

    @Test
    void refusesARequestOverTheLimit() throws Exception {
        send("POST", "/api/v1/auth/srp/start");

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(response.getContentAsString()).contains("RATE_LIMIT_EXCEEDED");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void refusesWithServiceUnavailableWhenRedisFails() throws Exception {
        when(limiter.allow(anyString(), anyString(), anyLong(), anyLong()))
                .thenThrow(new RedisConnectionFailureException("down"));

        send("POST", "/api/v1/auth/srp/start");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("RATE_LIMIT_UNAVAILABLE");
        assertThat(chain.getRequest()).isNull();
    }

    private void send(String method, String path) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        request.setRemoteAddr(ADDRESS);
        filter.doFilter(request, response, chain);
    }
}
