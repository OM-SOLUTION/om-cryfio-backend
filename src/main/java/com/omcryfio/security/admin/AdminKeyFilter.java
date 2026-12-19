package com.omcryfio.security.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.AdminKeyVerifier;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

public class AdminKeyFilter extends OncePerRequestFilter {
    public static final String ADMIN_PATH_PREFIX = "/api/v1/admin";
    public static final String ADMIN_AUTHORITY = "ADMIN_KEY";
    private final AdminKeyVerifier adminKeyVerifier;
    private final ObjectMapper objectMapper;

    public AdminKeyFilter(AdminKeyVerifier adminKeyVerifier, ObjectMapper objectMapper) {
        this.adminKeyVerifier = adminKeyVerifier;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith(ADMIN_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Optional<AdminCaller> caller = adminKeyVerifier.authenticated(request);
        if (caller.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            objectMapper.writeValue(
                    response.getOutputStream(),
                    ApiResponse.error(
                            HttpServletResponse.SC_FORBIDDEN,
                            ErrorCode.FORBIDDEN.name(),
                            "Access denied",
                            List.of()
                    )
            );
            return;
        }
        request.setAttribute(AdminKeyVerifier.CALLER_ATTRIBUTE, caller.get());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                caller.get().keyName(),
                null, List.of(new SimpleGrantedAuthority(ADMIN_AUTHORITY))
        ));
        SecurityContextHolder.setContext(context);
        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

}
