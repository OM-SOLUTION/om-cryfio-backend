package com.omcryfio.account.services;

import com.omcryfio.account.domain.RegistrationSettings;
import com.omcryfio.account.domain.enums.RegistrationMode;
import com.omcryfio.account.repository.RegistrationSettingsRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.security.admin.AdminCaller;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class RegistrationSettingsService {
    private static final int MAX_INVITE_CODE_LENGTH = 64;
    private static final Pattern INVITE_CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{6,64}$");
    private static final String GENERATED_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    private static final int GENERATED_CODE_LENGTH = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RegistrationSettingsRepository registrationSettingsRepository;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public RegistrationSettings current() {
        return registrationSettingsRepository.findById(RegistrationSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("Registration settings are missing"));
    }

    @Transactional
    public RegistrationSettings changeMode(RegistrationMode mode, AdminCaller caller) {
        RegistrationSettings settings = lockSettings();
        RegistrationMode previous = settings.getMode();
        if (previous == mode) {
            return settings;
        }
        boolean codeGenerated = false;
        if (mode == RegistrationMode.INVITE_ONLY && settings.getInviteCode() == null) {
            settings.changeInviteCode(generatedCode());
            codeGenerated = true;
        }
        settings.changeMode(mode);
        auditService.record(
                caller,
                AuditAction.REGISTRATION_MODE_CHANGED,
                null,
                Map.of(
                        "from", previous.name(),
                        "to", mode.name(),
                        "inviteCodeGenerated", codeGenerated
                ));
        return settings;
    }

    /**
     * Empty or missing code → a random one is generated. The code itself is never audited.
     */
    @Transactional
    public RegistrationSettings changeInviteCode(String requestedCode, AdminCaller caller) {
        boolean generated = requestedCode == null || requestedCode.isBlank();
        String code = generated ? generatedCode() : validateCode(requestedCode.trim());
        RegistrationSettings settings = lockSettings();
        settings.changeInviteCode(code);
        auditService.record(
                caller,
                AuditAction.REGISTRATION_INVITE_CODE_CHANGED,
                null,
                Map.of("generated", generated)
        );
        return settings;
    }

    /**
     * Called once at startup: copies the .env values into the table if it's still empty.
     */
    @Transactional
    public void seedIfMissing(boolean inviteOnly, String envInviteCode) {
        if (registrationSettingsRepository.existsById(RegistrationSettings.SINGLETON_ID)) {
            return;
        }
        String code = envInviteCode == null ||
                envInviteCode.isBlank() ? null : envInviteCode.trim();
        if (code != null && code.length() > MAX_INVITE_CODE_LENGTH) {
            throw new IllegalStateException("REGISTRATION_INVITE_CODE cannot exceed " + MAX_INVITE_CODE_LENGTH + " characters");
        }
        if (inviteOnly && code == null) {
            throw new IllegalStateException("REGISTRATION_INVITE_CODE is required when invite-only registration is enabled");
        }
        RegistrationMode mode = inviteOnly ? RegistrationMode.INVITE_ONLY : RegistrationMode.OPEN;
        registrationSettingsRepository.insertIfMissing(mode.name(), code);
    }

    private RegistrationSettings lockSettings() {
        return registrationSettingsRepository.findByIdForUpdate(RegistrationSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("Registration settings are missing"));
    }

    private static String validateCode(String code) {
        if (!INVITE_CODE_PATTERN.matcher(code).matches()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Invite code must be 6 to 64 letters, numbers, '-' or '_'");
        }
        return code;
    }

    private static String generatedCode() {
        StringBuilder code = new StringBuilder(GENERATED_CODE_LENGTH);
        for (int i = 0; i < GENERATED_CODE_LENGTH; i++) {
            code.append(GENERATED_CODE_ALPHABET.charAt(RANDOM.nextInt(GENERATED_CODE_ALPHABET.length())));
        }
        return code.toString();
    }
}
