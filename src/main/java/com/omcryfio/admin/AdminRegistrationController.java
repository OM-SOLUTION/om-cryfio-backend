package com.omcryfio.admin;

import com.omcryfio.account.domain.enums.RegistrationMode;
import com.omcryfio.account.services.RegistrationSettingsService;
import com.omcryfio.admin.dto.AdminRegistrationSettingsResponse;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.security.AdminKeyVerifier;
import com.omcryfio.security.admin.AdminCaller;
import com.omcryfio.security.admin.AdminScope;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/registration")
public class AdminRegistrationController {
    private final AdminKeyVerifier adminKeyVerifier;
    private final RegistrationSettingsService registrationSettingsService;

    @GetMapping
    public ResponseEntity<ApiResponse<AdminRegistrationSettingsResponse>> get(HttpServletRequest request) {
        adminKeyVerifier.requireScope(request, AdminScope.REGISTRATION_MANAGE);
        return ok(
                "REGISTRATION_SETTINGS_RETRIEVED",
                "Registration settings retrieved",
                AdminRegistrationSettingsResponse.from(
                        registrationSettingsService.current()
                )
        );
    }

    @PutMapping("/mode")
    public ResponseEntity<ApiResponse<AdminRegistrationSettingsResponse>> changeMode(
            HttpServletRequest request,
            @Valid @RequestBody ChangeModeRequest body
    ) {
        AdminCaller caller = adminKeyVerifier.requireScope(request, AdminScope.REGISTRATION_MANAGE);
        var settings = registrationSettingsService.changeMode(body.mode(), caller);
        log.warn("Registration mode set to {} by admin key '{}'", body.mode(), caller.keyName());
        return ok(
                "REGISTRATION_MODE_CHANGED",
                "Registration mode changed",
                AdminRegistrationSettingsResponse.from(settings)
        );
    }

    @PutMapping("/invite-code")
    public ResponseEntity<ApiResponse<AdminRegistrationSettingsResponse>> changeInviteCode(
            HttpServletRequest request,
            @Valid @RequestBody(required = false) ChangeInviteCodeRequest body
    ) {
        AdminCaller caller = adminKeyVerifier.requireScope(request, AdminScope.REGISTRATION_MANAGE);
        var settings = registrationSettingsService.changeInviteCode(body == null ? null : body.inviteCode(), caller);
        log.warn("Registration invite code changed by admin key '{}'", caller.keyName());
        return ok(
                "REGISTRATION_INVITE_CODE_CHANGED",
                "Invite code changed",
                AdminRegistrationSettingsResponse.from(settings)
        );
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(String code, String message, T data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        code,
                        message,
                        data
                ));
    }

    public record ChangeModeRequest(
            @NotNull(message = "Mode is required")
            RegistrationMode mode
    ) {
    }

    public record ChangeInviteCodeRequest(
            @Size(max = 64, message = "Invite code cannot exceed 64 characters")
            String inviteCode
    ) {
    }
}
