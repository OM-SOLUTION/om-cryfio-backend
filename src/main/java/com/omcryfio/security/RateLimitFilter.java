package com.omcryfio.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.common.api.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class RateLimitFilter  extends OncePerRequestFilter {

    private static final long WINDOW_SECONDS = 60;

    private final RequestRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    public RateLimitFilter (RequestRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        boolean adminPath = request.getServletPath().startsWith("/api/v1/admin/");
        boolean limitMethod = adminPath || "POST".equalsIgnoreCase(request.getMethod());
        return !limitMethod || limitFor(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        Limit limit = limitFor(request);
        final boolean allowed;

        try {
            allowed = rateLimiter.allow(
                    limit.category(),
                    request.getRemoteAddr(),
                    limit.maxRequests(),
                    WINDOW_SECONDS
            );
        } catch (DataAccessException | IllegalStateException exception) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json");

            objectMapper.writeValue(response.getOutputStream(), ApiResponse.error(
                            503,
                            "RATE_LIMIT_UNAVAILABLE",
                            "Service temporarily unavailable",
                            List.of()
                    )
            );
            return;
        }

        if (!allowed) {
            response.setStatus(429);
            response.setHeader("Retry-After", Long.toString(WINDOW_SECONDS));
            response.setContentType("application/json");

            objectMapper.writeValue(response.getOutputStream(), ApiResponse.error(
                            429,
                            "RATE_LIMIT_EXCEEDED",
                            "Too many requests. Please try again later",
                            List.of()
                    )
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    private Limit limitFor(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path.equals("/api/v1/registrations") || path.startsWith("/api/v1/registrations/")) {
            return new Limit("registration", 10);
        }
        return switch (path) {
            case "/api/v1/auth/srp/start" ->
                    new Limit("auth-start", 10);

            case "/api/v1/auth/srp/finish" ->
                    new Limit("auth-finish", 20);

            case "/api/v1/auth/refresh" ->
                    new Limit("auth-refresh", 30);

            case "/api/v1/account-deletion/request" ->
                    new Limit("account-deletion-request", 5);

            case "/api/v1/account-deletion/confirm" ->
                    new Limit("account-deletion-confirm", 10);

            case "/api/v1/admin/maintenance" ->
                    new Limit("admin", 5);

            default -> null;
        };
    }

    private record Limit(String category, long maxRequests) {}
}