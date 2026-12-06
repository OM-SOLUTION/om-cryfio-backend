package com.omcryfio.authentication.session;

import com.omcryfio.account.domain.AccountSession;
import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountSessionRepository;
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


    @Transactional(noRollbackFor = RefreshTokenReuseException.class)
    public RefreshTokenResponse refresh(RefreshTokenRequest request){
        byte[] refreshTokenHash = sessionTokenService.hashRefreshToken(request.refreshToken());

        AccountSession session = accountSessionRepository
                .findByRefreshTokenHashForUpdate(refreshTokenHash)
                .orElse(null);

        if(session == null){
            revokeSessionForReusedToken(refreshTokenHash);
            throw invalidRefreshToken();
        }

        Instant now = Instant.now();

        if(!session.isUsable(now) || session.getAccount().getStatus() != AccountStatus.ACTIVE ){
            throw invalidRefreshToken();
        }
        SessionTokenService.RefreshToken nextRefreshToken = sessionTokenService.rotateRefreshToken(session.getExpiresAt());
        usedRefreshTokenRepository.save(UsedRefreshToken.create(refreshTokenHash,session,now));
        session.rotateRefreshToken(nextRefreshToken.hash());
        String accessToken = sessionTokenService.createAccessToken(
                session.getAccount().getId(),
                session.getId(),
                now
        );
        return new RefreshTokenResponse(accessToken,nextRefreshToken.value());
    }

    private void revokeSessionForReusedToken(byte[] refreshTokenHash){
        UUID sessionId = usedRefreshTokenRepository.findByTokenHash(refreshTokenHash)
                .map(usedRefreshToken -> usedRefreshToken.getSession().getId())
                .orElse(null);

        if(sessionId == null){
            return;
        }

        AccountSession session = accountSessionRepository.findByIdForUpdate(sessionId)
                .orElse(null);

        Instant now  = Instant.now();
        if(session != null && session.isUsable(now)){
            session.revoke(now);
            throw new RefreshTokenReuseException();
        }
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
