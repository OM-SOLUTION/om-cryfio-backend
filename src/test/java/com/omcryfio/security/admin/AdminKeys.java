package com.omcryfio.security.admin;

import com.omcryfio.security.AdminKeyVerifier;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Test keys and verifier setup shared by the admin key tests. */
public final class AdminKeys {

    public static final String OWNER_KEY = "test-owner-key-0123456789-abcdefghij";
    public static final String OPS_KEY = "test-ops-key-0123456789-abcdefghijkl";

    private AdminKeys() {
    }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public static AdminKeyProperties.KeyConfig key(Set<AdminScope> scopes, String... hashes) {
        AdminKeyProperties.KeyConfig config = new AdminKeyProperties.KeyConfig();
        config.setHashes(List.of(hashes));
        config.setScopes(scopes);
        return config;
    }

    public static AdminKeyVerifier verifier() {
        AdminKeyProperties properties = new AdminKeyProperties();
        properties.getKeys().put("owner", key(EnumSet.allOf(AdminScope.class), sha256(OWNER_KEY)));
        properties.getKeys().put("ops", key(Set.of(AdminScope.OPS_MAINTENANCE), sha256(OPS_KEY)));
        return new AdminKeyVerifier(properties);
    }
}
