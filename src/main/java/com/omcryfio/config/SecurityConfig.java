package com.omcryfio.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.omcryfio.authentication.session.JwtSessionAuthenticationFilter;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.RateLimitFilter;
import com.omcryfio.security.RequestRateLimiter;
import com.omcryfio.security.admin.AdminKeyFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtSessionAuthenticationFilter jwtSessionAuthenticationFilter,
            RequestRateLimiter requestRateLimiter,
            AdminKeyVerifier adminKeyVerifier,
            ObjectMapper objectMapper
    ) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize ->
                        authorize
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/registrations/**"
                                ).permitAll()
                                .requestMatchers(
                                        HttpMethod.PUT,
                                        "/api/v1/registrations/encryption-material"
                                ).permitAll()
                                .requestMatchers(
                                        "/v3/api-docs/**",
                                        "/swagger-ui/**",
                                        "/swagger-ui.html"
                                ).permitAll()
                                .requestMatchers("/actuator/health")
                                .permitAll()
                                .requestMatchers(HttpMethod.GET, "/api/v1/status")
                                .permitAll()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/auth/srp/start"
                                )
                                .permitAll()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/auth/srp/finish"
                                )
                                .permitAll()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/auth/refresh"
                                )
                                .permitAll()
                                .requestMatchers(
                                        HttpMethod.POST,
                                        "/api/v1/account-deletion/request",
                                        "/api/v1/account-deletion/confirm"
                                )
                                .permitAll()
                                .requestMatchers("/api/v1/admin/**")
                                .hasAuthority(AdminKeyFilter.ADMIN_AUTHORITY)
                                .anyRequest()

                                .authenticated()

                )
                .addFilterBefore(jwtSessionAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new RateLimitFilter(requestRateLimiter, objectMapper), JwtSessionAuthenticationFilter.class)
                .addFilterAfter(new AdminKeyFilter(adminKeyVerifier,objectMapper), RateLimitFilter.class)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable).exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, authenticationException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            objectMapper.writeValue(response.getOutputStream(), ApiResponse.error(
                                    HttpServletResponse.SC_UNAUTHORIZED,
                                    ErrorCode.UNAUTHORIZED.name(),
                                    ErrorCode.UNAUTHORIZED.getDefaultMessage(),
                                    List.of()
                            ));
                        })
                );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${omcryfio.cors.allowed-origins:}") List<String> allowedOrigins
    ) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedMethods(List.of("POST"));
        configuration.setAllowedHeaders(List.of("Content-Type"));
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/account-deletion/**", configuration);
        return source;
    }
}