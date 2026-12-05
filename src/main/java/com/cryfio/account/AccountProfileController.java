package com.cryfio.account;
import com.cryfio.account.dto.AccountProfileResponse;
import com.cryfio.account.services.AccountProfileService;
import com.cryfio.authentication.session.AuthenticatedSession;
import com.cryfio.common.api.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/account")
public class AccountProfileController {
    private final AccountProfileService accountProfileService;

    @GetMapping("/profile")
    public ResponseEntity<ApiResponse<AccountProfileResponse>> getProfile(
            @AuthenticationPrincipal AuthenticatedSession currentSession
    ){
        AccountProfileResponse result = accountProfileService.getForAccount(currentSession.accountId());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ACCOUNT_PROFILE_RETRIEVED",
                        "Account profile retrieved successfully",
                        result
                ));
    }
}
