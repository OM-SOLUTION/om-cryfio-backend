package com.omcryfio.security.admin;

import java.util.Set;

public record AdminCaller(
        String keyName,
        Set<AdminScope> scopes,
        String actingUser,
        String requestId,
        String ipAddress
) {}
