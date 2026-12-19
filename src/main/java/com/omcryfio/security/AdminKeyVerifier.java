package com.omcryfio.security;


import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminKeyProperties;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;

@Slf4j
@Component
public class AdminKeyVerifier {
    public static final String KEY_HEADER = "X-Admin-Key";
    public static final String ACTING_USER_HEADER = "X-Acting-User";
    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String CALLER_ATTRIBUTE = AdminCaller.class.getName();
    private static final int MIN_KEY_LENGTH = 32;
    private static final int MAX_KEY_LENGTH = 256;
    private static final int MAX_HASHES_PER_KEY = 2;
    private static final int MAX_ACTING_USER_LENGTH = 128;
    private static final Pattern SHA256_HEX = Pattern.compile("^[0-9a-f]{64}$");
    private static final Pattern REQUEST_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    private final List<RoleKey> roleKeys;

    public AdminKeyVerifier(AdminKeyProperties properties) {
        List<RoleKey> loaded = new ArrayList<>();
        properties.getKeys().forEach((name, config) -> {
            List<byte[]> hashes = config.getHashes().stream()
                    .map(String::trim)
                    .filter(hash -> !hash.isEmpty())
                    .map(hash -> parseHash(name, hash))
                    .toList();
            if (hashes.size() > MAX_HASHES_PER_KEY) {
                throw new IllegalStateException("Admin key '" + name + "' has more than " + MAX_HASHES_PER_KEY + " hashes");
            }
            if (hashes.isEmpty()) {
                log.info("Admin key '{}' has no hash; it is disabled", name);
                return;
            }
            loaded.add(new RoleKey(name, hashes, Set.copyOf(config.getScopes())));
        });
        if (loaded.isEmpty()) {
            log.warn("No admin key is configured; admin endpoints are disabled");
        }
        this.roleKeys = List.copyOf(loaded);
    }

    public Optional<AdminCaller> authenticated(HttpServletRequest request) {
        RoleKey key = match(request.getHeader(KEY_HEADER));
        if(key == null){
            log.warn("Rejected admin request with an invalid key");
            return Optional.empty();
        }
        return Optional.of(new AdminCaller(
                key.name(),
                key.scopes(),
                actingUser(request),
                requestId(request),
                request.getRemoteAddr()
        ));
    }

    public AdminCaller requireScope(HttpServletRequest request, AdminScope requiredScope) {
        if(!(request.getAttribute(CALLER_ATTRIBUTE) instanceof  AdminCaller caller)){
            throw new ApiException(ErrorCode.FORBIDDEN, "Access denied");
        }
        if(requiredScope != null && !caller.scopes().contains(requiredScope)){
            log.warn("Admin key '{}' does not have scope {}", caller.keyName(), requiredScope);
            throw new ApiException(ErrorCode.FORBIDDEN, "Access denied");
        }
        return caller;
    }


    private RoleKey match(String providedKey) {
        if (
                providedKey == null ||
                        providedKey.length() < MIN_KEY_LENGTH ||
                        providedKey.length() > MAX_KEY_LENGTH
        ) {
            return null;
        }
        byte[] providedHash = sha256(providedKey);
        RoleKey matched = null;
        for (RoleKey key : roleKeys) {
            for (byte[] hash : key.hashes()) {
                if (MessageDigest.isEqual(hash, providedHash)) {
                    matched = key;
                }
            }
        }
        return matched;
    }

    private static String actingUser(HttpServletRequest request) {
        String value = request.getHeader(ACTING_USER_HEADER);
        if (value == null) {
            return null;
        }
        String cleaned = value.replaceAll("\\p{Cntrl}", "").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        return cleaned.length() > MAX_ACTING_USER_LENGTH ? cleaned.substring(0, MAX_ACTING_USER_LENGTH) : cleaned;
    }

    private static String requestId(HttpServletRequest request) {
        String value = request.getHeader(REQUEST_ID_HEADER);
        return value != null && REQUEST_ID.matcher(value).matches() ? value : null;
    }

    private static byte[] parseHash(String keyName, String hash) {
        String normalized = hash.toLowerCase(Locale.ROOT);
        if (!SHA256_HEX.matcher(normalized).matches()) {
            throw new IllegalStateException("Admin key '" + keyName + "' has a hash that is not 64 hex characters");
        }
        return HexFormat.of().parseHex(normalized);
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 must be available in the Java runtime", exception);
        }
    }

    private record RoleKey(
            String name,
            List<byte[]> hashes,
            Set<AdminScope> scopes
    ) {
    }
}
