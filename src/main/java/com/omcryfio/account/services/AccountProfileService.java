package com.omcryfio.account.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.AccountProfile;
import com.omcryfio.account.dto.AccountProfileResponse;
import com.omcryfio.account.repository.AccountProfileRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountProfileService {
    private final AccountProfileRepository accountProfileRepository;

    @Transactional(readOnly = true)
    public AccountProfileResponse getForAccount(UUID accountId){
        AccountProfile profile = accountProfileRepository.findById(accountId)
                .orElseThrow(() -> new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Account profile was not found"));
        Account account = profile.getAccount();
        return new AccountProfileResponse(
                account.getId(),
                account.getEmail(),
                profile.getFirstName(),
                profile.getLastName(),
                profile.getUsername(),
                account.getQuotaBytes()
        );
    }
}
