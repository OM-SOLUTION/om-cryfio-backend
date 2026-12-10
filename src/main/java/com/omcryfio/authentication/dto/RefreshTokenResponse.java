package com.omcryfio.authentication.dto;

public record RefreshTokenResponse(
        String accessToken,
        String refreshToken
) {}
