package com.omcryfio.maintenance;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MaintenanceFilterTest {

    private final MaintenanceService service = mock(MaintenanceService.class);
    private final MaintenanceFilter filter =
            new MaintenanceFilter(service, new ObjectMapper().findAndRegisterModules());
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @Test
    void refusesApiRequestsDuringMaintenance() throws Exception {
        when(service.currentMessage()).thenReturn(Optional.of("Back at noon"));

        send("/api/v1/folders");

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("120");
        assertThat(response.getContentAsString()).contains("MAINTENANCE", "Back at noon");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void passesRequestsWhenMaintenanceIsOff() throws Exception {
        when(service.currentMessage()).thenReturn(Optional.empty());

        send("/api/v1/folders");

        assertThat(chain.getRequest()).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/status", "/actuator/health", "/swagger-ui.html"})
    void neverBlocksStatusHealthOrDocs(String path) throws Exception {
        send(path);

        assertThat(chain.getRequest()).isNotNull();
        verifyNoInteractions(service);
    }

    private void send(String path) throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        filter.doFilter(request, response, chain);
    }
}
