package com.omcryfio.account;

import com.omcryfio.account.services.AccountEncryptionMaterialService;
import com.omcryfio.account.dto.AccountEncryptionMaterialResponse;
import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.common.api.ApiResponse;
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
public class AccountEncryptionMaterialController {
    private final AccountEncryptionMaterialService accountEncryptionMaterialService;
    @GetMapping("/encryption-material")
    public ResponseEntity<ApiResponse<AccountEncryptionMaterialResponse>> getEncryptionMaterial(
            @AuthenticationPrincipal AuthenticatedSession currentSession
    ){
        AccountEncryptionMaterialResponse result = accountEncryptionMaterialService.getForAccount(currentSession.accountId());

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "ENCRYPTION_MATERIAL_RETRIEVED",
                        "Encryption material retrieved successfully",
                        result
                ));
    }

}
