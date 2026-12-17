package com.omcryfio.authentication;


import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.common.api.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
@RequiredArgsConstructor
public class PublicRequestSizeFilter extends OncePerRequestFilter {
    private static final int AUTH_MAX_BODY_BYTES = 16 * 1024;
    private static final int REGISTRATION_MAX_BODY_BYTES = 64 * 1024;
    private static final Set<String> PROTECTED_PATHS = Set.of(
            "/api/v1/auth/srp/start",
            "/api/v1/auth/srp/finish",
            "/api/v1/auth/refresh",
            "/api/v1/account-deletion/request",
            "/api/v1/account-deletion/confirm"
    );
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return maxBodyBytesFor(request) == 0;
    }

    private int maxBodyBytesFor(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getServletPath();

        if ("POST".equalsIgnoreCase(method) && PROTECTED_PATHS.contains(path)) {
            return AUTH_MAX_BODY_BYTES;
        }

        boolean registrationPost = "POST".equalsIgnoreCase(method)
                && (path.equals("/api/v1/registrations") || path.startsWith("/api/v1/registrations/"));

        boolean encryptionMaterialPut = "PUT".equalsIgnoreCase(method)
                && path.equals("/api/v1/registrations/encryption-material");

        if (registrationPost || encryptionMaterialPut) {
            return REGISTRATION_MAX_BODY_BYTES;
        }

        return 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        int maxBodyBytes = maxBodyBytesFor(request);
        if (request.getContentLengthLong() > maxBodyBytes) {
            sendPayLoadTooLarge(response, maxBodyBytes);
            return;
        }
        byte[] body = request.getInputStream().readNBytes(maxBodyBytes + 1);
        if (body.length > maxBodyBytes) {
            sendPayLoadTooLarge(response, maxBodyBytes);
            return;
        }
        filterChain.doFilter(new BufferedBodyRequest(request, body), response);
    }

    private void sendPayLoadTooLarge(HttpServletResponse response, int maxBodyBytes) throws IOException {
        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        response.setContentType("application/json");
        objectMapper.writeValue(
                response.getOutputStream(),
                ApiResponse.error(
                        HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
                        "REQUEST_BODY_TOO_LARGE",
                        "Request body exceeds " + maxBodyBytes + " bytes",
                        List.of()
                )
        );
    }

    private static final class BufferedBodyRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        private BufferedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("Non-blocking request reads are not supported");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String encoding = getCharacterEncoding();
            Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
            return new BufferedReader(
                    new InputStreamReader(getInputStream(), charset)
            );
        }
    }

}
