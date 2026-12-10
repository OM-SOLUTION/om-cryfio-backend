package com.omcryfio.authentication.session;

import java.util.UUID;

public record AuthenticatedSession(
        UUID accountId,
        UUID sessionId
) {}
