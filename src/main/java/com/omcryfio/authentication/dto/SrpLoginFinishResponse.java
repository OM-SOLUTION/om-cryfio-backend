package com.omcryfio.authentication.dto;

public record SrpLoginFinishResponse(
        String serverProof,
        String accessToken,
        String refreshToken
) {}
