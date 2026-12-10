package com.omcryfio.authentication.session;

import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountSessionRepository;
import com.omcryfio.account.repository.DeviceRefreshProofRepository;
import com.omcryfio.account.repository.UsedRefreshTokenRepository;
import com.omcryfio.authentication.dto.RefreshTokenRequest;
import com.omcryfio.authentication.dto.RefreshTokenResponse;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.omcryfio.account.domain.UsedRefreshToken;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SessionRefreshService {
    private static final Duration REUSE_GRACE_PERIOD = Duration.ofSeconds(30);

    private final AccountSessionRepository accountSessionRepository;
    private final UsedRefreshTokenRepository usedRefreshTokenRepository;
    private final SessionTokenService sessionTokenService;
    private final DeviceRefreshProofRepository deviceRefreshProofRepository;
    private final DeviceRefreshProofValidator deviceRefreshProofValidator;


    @Transactional(noRollbackFor = RefreshTokenReuseException.class)
    public RefreshTokenResponse refresh(RefreshTokenRequest request){
        byte[] refreshTokenHash = sessionTokenService.hashRefreshToken(request.refreshToken());

        AccountSession session = accountSessionRepository
                .findByRefreshTokenHashForUpdate(refreshTokenHash)
                .orElse(null);

        boolean reusedToken = session == null;
        UsedRefreshToken usedRefreshToken = null;
        if(reusedToken){
            usedRefreshToken = usedRefreshTokenRepository.findByTokenHash(refreshTokenHash)
                    .orElseThrow(this::invalidRefreshToken);
            session = accountSessionRepository.findByIdForUpdate(usedRefreshToken.getSession().getId())
                    .orElseThrow(this::invalidRefreshToken);
        }

        Instant now = Instant.now();

        if(!session.isUsable(now) || session.getAccount().getStatus() != AccountStatus.ACTIVE ){
            throw invalidRefreshToken();
        }
        String proofId = deviceRefreshProofValidator.validate(
                request.deviceRefreshProof(),
                session.getDevicePublicJwk(),
                request.refreshToken()
        );
        int inserted = deviceRefreshProofRepository.recordIfNew(
                UUID.randomUUID(),
                session.getId(),
                proofId,
                Instant.now().plusSeconds(120)
        );

        if (inserted == 0){
            throw invalidRefreshToken();
        }

        if(reusedToken){
            if(!usedRefreshToken.getUsedAt().plus(REUSE_GRACE_PERIOD).isAfter(now)){
                session.revoke(now);
                throw  new RefreshTokenReuseException();
            }
            SessionTokenService.RefreshToken retryRefreshToken = sessionTokenService.rotateRefreshToken(session.getExpiresAt());
            session.rotateRefreshToken(retryRefreshToken.hash());
            return issueTokens(session, retryRefreshToken, now);
        }

        SessionTokenService.RefreshToken nextRefreshToken = sessionTokenService.rotateRefreshToken(session.getExpiresAt());

        usedRefreshTokenRepository.save(
                UsedRefreshToken.create(refreshTokenHash,session,now)
        );

        session.rotateRefreshToken(nextRefreshToken.hash());

        return issueTokens(session, nextRefreshToken, now);
    }
    private RefreshTokenResponse issueTokens(AccountSession session,
                                             SessionTokenService.RefreshToken refreshToken,
                                             Instant now
    ){
        String accessToken = sessionTokenService.createAccessToken(
                session.getAccount().getId(),
                session.getId(),
                now
        );
        return new RefreshTokenResponse(accessToken,refreshToken.value());
    }

    private ApiException invalidRefreshToken(){
        return new ApiException(ErrorCode.UNAUTHORIZED,"Invalid, expired, or revoked refresh token");
    }
    private static final class RefreshTokenReuseException extends ApiException {
        private RefreshTokenReuseException(){
            super(ErrorCode.UNAUTHORIZED,"Invalid, expired, or revoked refresh token");
        }
    }
}
