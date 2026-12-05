package com.cryfio.account.services;

import com.cryfio.account.domain.Account;
import com.cryfio.account.domain.AccountProfile;
import com.cryfio.account.dto.AccountProfileResponse;
import com.cryfio.account.repository.AccountProfileRepository;
import com.cryfio.common.exception.ApiException;
import com.cryfio.common.exception.ErrorCode;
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
