package com.omcryfio.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.common.api.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.web.filter.OncePerRequestFilter;
import java.util.List;
import java.io.IOException;



public class RegistrationRateLimitFilter extends OncePerRequestFilter {

    private final RequestRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    public RegistrationRateLimitFilter(RequestRateLimiter  rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean registrationPath = path.equals("/api/v1/registrations") || path.startsWith("/api/v1/registrations/");
        return !"POST".equalsIgnoreCase(request.getMethod()) || !registrationPath;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        final boolean allowed;

        try {
            allowed = rateLimiter.allow(
                    "registration",
                    request.getRemoteAddr(),
                    10,
                    60
            );
        } catch (DataAccessException | IllegalStateException exception) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json");
            objectMapper.writeValue(response.getOutputStream(),  ApiResponse.error(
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
            response.setHeader("Retry-After", "60");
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
}
