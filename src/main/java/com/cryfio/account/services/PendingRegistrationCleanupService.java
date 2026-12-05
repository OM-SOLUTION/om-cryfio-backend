package com.cryfio.account.services;

import com.cryfio.account.domain.Account;
import com.cryfio.account.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class PendingRegistrationCleanupService {
    private final AccountRepository accountRepository;
    @Scheduled(
            initialDelayString = "${omcryfio.registration-cleanup.initial-delay-ms:60000}",
            fixedDelayString = "${omcryfio.registration-cleanup.fixed-delay-ms:60000}"
    )
    @Transactional
    public void deleteExpiredRegistrations(){
        Instant cutoff = Instant.now().minus(Account.REGISTRATION_PHASE_TTL);
        int deleted = accountRepository.deleteExpiredPendingAccounts(cutoff);
        if(deleted > 0){
            log.info("Deleted {} expired pending registrations", deleted);
        }
    }
}
