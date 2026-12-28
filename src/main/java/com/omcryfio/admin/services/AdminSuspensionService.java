package com.omcryfio.admin.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.FileVerificationJob;
import com.omcryfio.resource.domain.FileVersion;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVerificationJobRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.security.admin.AdminCaller;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminSuspensionService {
    private final AccountRepository accountRepository;
    private final AccountSessionRepository accountSessionRepository;
    private final AuditService auditService;
    private final FileVerificationJobRepository verificationJobRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional

    public SuspensionResult suspend(UUID accountId, String reason, AdminCaller caller) {
        String validatedReason = validateReason(reason);
        Account account = findByIdForUpdate(accountId);
        final boolean deferred;
        try {
            deferred = account.requestSuspension();
        } catch (IllegalStateException exception) {
            throw new ApiException(ErrorCode.CONFLICT, "Account cannot be suspended in its current state");
        }
        Instant now = Instant.now();
        int cancelledUploads = cancelInProgressUploads(accountId, now);
        int revokedSessions = 0;
        if (!deferred) {
            revokedSessions = accountSessionRepository.revokeAllForAccount(
                    accountId,
                    now
            );
        }
        auditService.record(
                caller,
                deferred ?
                        AuditAction.ACCOUNT_SUSPENDED_DEFERRED :
                        AuditAction.ACCOUNT_SUSPENDED,
                accountId,
                Map.of(
                        "reason", validatedReason,
                        "revokedSessions", revokedSessions,
                        "cancelledUploads",cancelledUploads
                )
        );
        return new SuspensionResult(
                account.getStatus(),
                deferred,
                revokedSessions
        );
    }

    @Transactional
    public SuspensionResult clearSuspension(UUID accountId, AdminCaller caller) {
        Account account = findByIdForUpdate(accountId);
        final boolean clearedDeferredSuspension;
        try {
            clearedDeferredSuspension = account.clearSuspension();
        } catch (IllegalStateException exception) {
            throw new ApiException(
                    ErrorCode.CONFLICT,
                    "Account has no suspension to clear"
            );
        }
        auditService.record(
                caller,
                AuditAction.ACCOUNT_SUSPENSION_CLEARED,
                accountId,
                Map.of("deferred", clearedDeferredSuspension)
        );
        return new SuspensionResult(
                account.getStatus(),
                clearedDeferredSuspension,
                0
        );
    }

    private Account findByIdForUpdate(UUID accountId) {
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found"));
    }


    private String validateReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "A suspension reason is required");
        }
        String trimmed = reason.trim();
        if (
                trimmed.length() > 500 ||
                        trimmed.chars().anyMatch(Character::isISOControl)
        ) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Suspension reason must be at most 500 characters and contain no control characters");
        }
        return trimmed;
    }

    private int cancelInProgressUploads(UUID accountId, Instant now) {
        List<FileVerificationJob> jobs = verificationJobRepository.findUnfinishedByOwnerForUpdate(accountId);
        for (FileVerificationJob job : jobs) {
            job.cancelForSuspension(now);
        }
        List<FileVersion> versions = fileVersionRepository.findUnfinishedByOwnerForUpdate(accountId);
        for (FileVersion version : versions) {
            if (!version.isUploadUrlExpiryTracked()) {
                throw new IllegalStateException("Cannot cancel an upload without a tracked URL expiry");
            }
            if (version.getStatus() == FileVersionStatus.PENDING_UPLOAD) {
                version.markForCleanup();
            } else if (version.getStatus() == FileVersionStatus.VERIFYING) {
                version.markVerificationFailed();
            }
        }
        return versions.size();


    }

    public record SuspensionResult(
            AccountStatus status,
            boolean deferred,
            int revokedSessions
    ) {
    }
}
