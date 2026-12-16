package com.omcryfio.account.services;

import com.omcryfio.account.domain.Account;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.dto.AccountDeletionRequest;
import com.omcryfio.account.dto.AccountDeletionResponse;
import com.omcryfio.account.dto.ConfirmAccountDeletionRequest;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountDeletionService {
    private static final String KEY_PREFIX = "account-deletion:code:";
    private static final String COOLDOWN_PREFIX = "account-deletion:cooldown:";
    private static final Duration RESEND_COOLDOWN = Duration.ofMinutes(1);
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final long MAX_ATTEMPTS = 5;
    private final AccountRepository accountRepository;
    private final AccountSessionRepository accountSessionRepository;
    private final VerificationCodeGenerator verificationCodeGenerator;
    private final VerificationCodeSender verificationCodeSender;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;


    public void requestDeletion(AccountDeletionRequest request) {
        String email = normalizeEmail(request.email());
        String code = verificationCodeGenerator.generate();
        String codeHash = passwordEncoder.encode(code);
        Optional<Account> account =  accountRepository.findByEmail(email);
        if(account.isEmpty() || account.get().getStatus() != AccountStatus.ACTIVE){
            return;
        }
        Boolean cooldownStarted = redisTemplate.opsForValue()
                .setIfAbsent(COOLDOWN_PREFIX + email,"1",RESEND_COOLDOWN);
        if(!Boolean.TRUE.equals(cooldownStarted)){
            return;
        }
        String key = redisKey(email);
        redisTemplate.opsForHash().putAll(key, Map.of("hash",codeHash,"attempts", "0"));
        redisTemplate.expire(key,CODE_TTL);
        verificationCodeSender.sendAccountDeletionCode(email,code, Instant.now().plus(CODE_TTL));
    }

    @Transactional
    public AccountDeletionResponse confirmDeletion(ConfirmAccountDeletionRequest request){
        String email =  normalizeEmail(request.email());
        String key = redisKey(email);
        Object storedHash = redisTemplate.opsForHash().get(key,"hash");
        if(storedHash == null){
            throw new ApiException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }
        Long attempts = redisTemplate.opsForHash().increment(key, "attempts", 1);
        if (attempts > MAX_ATTEMPTS) {
            redisTemplate.delete(key);
            throw new ApiException(ErrorCode.VERIFICATION_ATTEMPTS_EXCEEDED);
        }
        if (!passwordEncoder.matches(request.code(), storedHash.toString())) {
            throw new ApiException(ErrorCode.VERIFICATION_CODE_INVALID);
        }
        redisTemplate.delete(key);
        Account account = accountRepository.findByEmail(email)
                .flatMap(value -> accountRepository.findByIdForUpdate(value.getId()))
                .filter(value -> value.getStatus() == AccountStatus.ACTIVE)
                .orElseThrow(()-> new ApiException(ErrorCode.VERIFICATION_CODE_INVALID));
        Instant now = Instant.now();
        account.requestDeletion(now);

        accountSessionRepository.revokeAllForAccount(account.getId(),now);
        log.info("Account {} scheduled for deletion at {}", account.getId(), account.getPurgeScheduledAt());
        return new AccountDeletionResponse(account.getPurgeScheduledAt());
    }


    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String redisKey(String email) {
        return KEY_PREFIX + email;
    }
}
