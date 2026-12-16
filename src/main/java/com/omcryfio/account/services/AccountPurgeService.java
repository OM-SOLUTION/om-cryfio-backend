package com.omcryfio.account.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.resource.repository.FileVersionKeyEnvelopeRepository;
import com.omcryfio.resource.repository.FileVersionRepository;
import com.omcryfio.resource.repository.ResourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountPurgeService {
    private final AccountRepository accountRepository;
    private final FileVersionRepository fileVersionRepository;
    private final FileVersionKeyEnvelopeRepository fileVersionKeyEnvelopeRepository;
    private final ResourceRepository resourceRepository;

    @Transactional(readOnly = true)
    public List<UUID> findDueAccounts(int limit) {
        return accountRepository.findDueForPurge(Instant.now(), limit);
    }

    @Transactional(readOnly = true)
    public List<String> findStorageKeys(UUID accountId) {
        return fileVersionRepository.findStorageObjectKeysByOwnerId(accountId);
    }

    @Transactional
    public boolean deleteAccountData(UUID accountId) {
        Optional<Account> account = accountRepository.findByIdForUpdate(accountId)
                .filter(value -> value.getStatus() == AccountStatus.DELETION_PENDING)
                .filter(value -> !value.getPurgeScheduledAt().isAfter(Instant.now()));
        if (account.isEmpty()) {
            return false;
        }
        fileVersionKeyEnvelopeRepository.deleteAllByRecipient(accountId);
        resourceRepository.detachAllByOwner(accountId);
        resourceRepository.deleteAllByOwner(accountId);
        accountRepository.delete(account.get());
        return true;
    }

}
