package com.omcryfio.admin.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountProfile;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountProfileRepository;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.admin.dto.AdminAccountDetailResponse;
import com.omcryfio.admin.dto.AdminAccountSummaryResponse;
import com.omcryfio.admin.dto.AdminPageResponse;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.repository.FileVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminAccountService {
    public static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_EMAIL_FILTER_LENGTH = 320;

    private final AccountRepository accountRepository;
    private final AccountProfileRepository accountProfileRepository;
    private final AccountSessionRepository accountSessionRepository;
    private final FileVersionRepository fileVersionRepository;

    @Transactional(readOnly = true)
    public AdminPageResponse<AdminAccountSummaryResponse> search(String email, AccountStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "page must be 0 or more and size between 1 and " + MAX_PAGE_SIZE);
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));

        return AdminPageResponse.of(accountRepository.searchForAdmin(
                        status,
                        toEmailPattern(email),
                        pageable
                ).map(AdminAccountSummaryResponse::from)
        );
    }

    @Transactional(readOnly = true)
    public AdminAccountDetailResponse get(UUID accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND, "Account not found"));
        AccountProfile profile = accountProfileRepository.findById(accountId).orElse(null);
        long usedBytes = fileVersionRepository.sumEncryptedBytesByOwnerAndStatusIn(
                accountId,
                FileVersionStatus.COUNTED_IN_QUOTA
        );
        List<AdminAccountDetailResponse.Session> sessions = accountSessionRepository.findAllByAccount_IdAndRevokedAtIsNullAndExpiresAtAfterOrderByLastActivityAtDesc(
                accountId, Instant.now()
        )
                .stream()
                .map(AdminAccountDetailResponse.Session::from)
                .toList();
        return AdminAccountDetailResponse.from(account, profile, usedBytes, sessions);
    }

    private static String toEmailPattern(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > MAX_EMAIL_FILTER_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Email filter is too long");
        }
        String escaped = normalized.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
