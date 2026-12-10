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


    @Transactional(noRollbackFor = RefreshTokenReuseException.class)
    public RefreshTokenResponse refresh(RefreshTokenRequest request){
        byte[] refreshTokenHash = sessionTokenService.hashRefreshToken(request.refreshToken());

        AccountSession session = accountSessionRepository
                .findByRefreshTokenHashForUpdate(refreshTokenHash)
                .orElse(null);

        if(session == null){
            return handleUsedRefreshToken(refreshTokenHash);
        }

        Instant now = Instant.now();

        if(!session.isUsable(now) || session.getAccount().getStatus() != AccountStatus.ACTIVE ){
            throw invalidRefreshToken();
        }
        SessionTokenService.RefreshToken nextRefreshToken = sessionTokenService.rotateRefreshToken(session.getExpiresAt());
        usedRefreshTokenRepository.save(UsedRefreshToken.create(refreshTokenHash,session,now));
        session.rotateRefreshToken(nextRefreshToken.hash());
        return issueTokens(session,nextRefreshToken,now);
    }
    private RefreshTokenResponse handleUsedRefreshToken(byte[] refreshTokenHash){
        UsedRefreshToken usedRefreshToken = usedRefreshTokenRepository.findByTokenHash(refreshTokenHash)
                .orElseThrow(this::invalidRefreshToken);
        AccountSession session = accountSessionRepository.findByIdForUpdate(usedRefreshToken.getSession().getId())
                .orElseThrow(this::invalidRefreshToken);
        Instant now = Instant.now();
        if(!session.isUsable(now) || session.getAccount().getStatus() != AccountStatus.ACTIVE){
            throw invalidRefreshToken();
        }
        if(usedRefreshToken.getUsedAt().plus(REUSE_GRACE_PERIOD).isAfter(now)){
            SessionTokenService.RefreshToken nextRefreshToken = sessionTokenService.rotateRefreshToken(session.getExpiresAt());
            session.rotateRefreshToken(nextRefreshToken.hash());
            return issueTokens(session,nextRefreshToken,now);
        }
        session.revoke(now);
        throw new RefreshTokenReuseException();
    }
    private RefreshTokenResponse issueTokens(
            AccountSession session,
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
