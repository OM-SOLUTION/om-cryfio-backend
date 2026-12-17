package com.omcryfio.maintenance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.common.api.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class MaintenanceFilter extends OncePerRequestFilter {
    static final String STATUS_PATH = "/api/v1/status";
    static final String ADMIN_PATH_PREFIX = "/api/v1/admin/";
    static final long RETRY_AFTER_SECONDS = 120;
    private final MaintenanceService maintenanceService;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return !path.startsWith("/api/") ||
                path.equals(STATUS_PATH) ||
                path.startsWith(ADMIN_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Optional<String> message = maintenanceService.currentMessage();
        if (message.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", Long.toString(RETRY_AFTER_SECONDS));
        response.setContentType("application/json");
        objectMapper.writeValue(response.getOutputStream(), new ApiResponse<>(
                Instant.now(),
                false,
                HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "MAINTENANCE",
                message.get(),
                new MaintenanceDetails(message.get()),
                List.of()
        ));
    }

    public record MaintenanceDetails(String message) {
    }
}
