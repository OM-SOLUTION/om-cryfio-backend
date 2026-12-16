package com.omcryfio.account;

import com.omcryfio.account.dto.AccountDeletionRequest;
import com.omcryfio.account.dto.AccountDeletionResponse;
import com.omcryfio.account.dto.ConfirmAccountDeletionRequest;
import com.omcryfio.account.services.AccountDeletionService;
import com.omcryfio.common.api.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/account-deletion")
public class AccountDeletionController {
    private final AccountDeletionService accountDeletionService;

    @PostMapping("/request")
    public ResponseEntity<ApiResponse<Void>> requestDeletion(
            @Valid @RequestBody AccountDeletionRequest request
    ) {
        accountDeletionService.requestDeletion(request);
        return ResponseEntity.accepted()
                .body(ApiResponse.success(
                        HttpStatus.ACCEPTED.value(),
                        "ACCOUNT_DELETION_CODE_SENT",
                        "If an account exists for this email, a deletion code has been sent",
                        null
                ));
    }

    @PostMapping("/confirm")
    public ResponseEntity<ApiResponse<AccountDeletionResponse>> confirmDeletion(
            @Valid @RequestBody ConfirmAccountDeletionRequest request
    ) {
        AccountDeletionResponse result = accountDeletionService.confirmDeletion(request);
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.ACCEPTED.value(),
                "ACCOUNT_DELETION_SCHEDULED",
                "Account deletion has been scheduled",
                result
        ));
    }
}
