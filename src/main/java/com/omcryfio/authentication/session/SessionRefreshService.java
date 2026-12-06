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


import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SessionRefreshService {
    private final AccountSessionRepository accountSessionRepository;
    private final UsedRefreshTokenRepository usedRefreshTokenRepository;
    private final SessionTokenService sessionTokenService;
    private final DeviceRefreshProofRepository deviceRefreshProofRepository;
    private final DeviceRefreshProofValidator devicePublicKeyValidator;


    @Transactional(noRollbackFor = RefreshTokenReuseException.class)
    public RefreshTokenResponse refresh(RefreshTokenRequest request){
        byte[] refreshTokenHash = sessionTokenService.hashRefreshToken(request.refreshToken());

        AccountSession session = accountSessionRepository
                .findByRefreshTokenHashForUpdate(refreshTokenHash)
                .orElse(null);

        boolean reusedToken = session == null;
        if(reusedToken){
            UUID sessionId = usedRefreshTokenRepository.findByTokenHash(refreshTokenHash)
                    .map(usedToken -> usedToken.getSession().getId())
                    .orElseThrow(this::invalidRefreshToken);
            session = accountSessionRepository.findByIdForUpdate(sessionId)
                    .orElseThrow(this::invalidRefreshToken);
        }

        Instant now = Instant.now();

        if(!session.isUsable(now) || session.getAccount().getStatus() != AccountStatus.ACTIVE ){
            throw invalidRefreshToken();
        }
        String proofId = devicePublicKeyValidator.validate(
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
            session.revoke(Instant.now());
            throw new RefreshTokenReuseException();
        }

        SessionTokenService.RefreshToken nextRefreshToken = sessionTokenService.rotateRefreshToken(session.getExpiresAt());

        usedRefreshTokenRepository.save(
                UsedRefreshToken.create(refreshTokenHash,session,now)
        );

        session.rotateRefreshToken(nextRefreshToken.hash());

        String accessToken = sessionTokenService.createAccessToken(
                session.getAccount().getId(),
                session.getId(),
                now
        );
        return new RefreshTokenResponse(accessToken,nextRefreshToken.value());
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
