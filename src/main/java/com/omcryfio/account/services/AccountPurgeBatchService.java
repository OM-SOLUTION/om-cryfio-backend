package com.omcryfio.account.services;

import com.omcryfio.storage.AzureBlobStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class AccountPurgeBatchService {
    private static final int BATCH_SIZE = 20;
    private final AccountPurgeService accountPurgeService;
    private final AzureBlobStorageService azureBlobStorageService;
    @Scheduled(
            initialDelayString = "${omcryfio.account-purge.initial-delay-ms:600000}",
            fixedDelayString = "${omcryfio.account-purge.fixed-delay-ms:3600000}"
    )
    @Transactional(propagation = Propagation.NEVER)
    public void runOnce() {
        for (UUID accountId : accountPurgeService.findDueAccounts(BATCH_SIZE)) {
            try {
                for (String storagekey : accountPurgeService.findStorageKeys(accountId)) {
                    azureBlobStorageService.deleteBlob(storagekey);
                }
                if (accountPurgeService.deleteAccountData(accountId)) {
                    log.info("Purged account {}", accountId);
                }
            } catch (RuntimeException exception) {
                log.warn("Account purge failed for {}, it will be retried", accountId, exception);
            }
        }
    }
}
