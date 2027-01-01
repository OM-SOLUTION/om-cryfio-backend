package com.omcryfio.notification.services;

import com.omcryfio.account.domain.enums.AccountStatus;
import com.omcryfio.account.repository.AccountRepository;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditService;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import com.omcryfio.notification.domain.NotificationAnnouncement;
import com.omcryfio.notification.domain.enums.NotificationAudience;
import com.omcryfio.notification.domain.enums.NotificationDeliveryMode;
import com.omcryfio.notification.dto.AnnouncementStatusResponse;
import com.omcryfio.notification.dto.CreateAnnouncementRequest;
import com.omcryfio.notification.dto.CreateAnnouncementResponse;
import com.omcryfio.notification.repository.NotificationAnnouncementRepository;
import com.omcryfio.security.admin.AdminCaller;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class AnnouncementService {
    private static final Pattern IDEMPOTENCY_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");
    private final NotificationAnnouncementRepository announcementRepository;
    private final AccountRepository accountRepository;
    private final AuditService auditService;

    @Transactional
    public CreateAnnouncementResponse create(
            String idempotencyKey,
            CreateAnnouncementRequest request,
            AdminCaller caller
    ) {
        String key = validateIdempotencyKey(idempotencyKey);
        if (request == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Request is required");
        }
        String title = validateText(request.title(), "Title", 120);
        String body = validateText(request.body(), "Body", 2000);

        if (request.audience() == null || request.deliveryMode() == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Audience and delivery mode are required");
        }

        validateAudience(request.audience(), request.accountId());
        if (request.deliveryMode() != NotificationDeliveryMode.IN_APP) {
            throw new ApiException(ErrorCode.CONFLICT, "Push delivery is not available yet");
        }
        NotificationAnnouncement existing = announcementRepository
                .findByIdempotencyKey(key)
                .orElse(null);

        if (existing != null) {
            return replayOrConflict(existing,request,title,body);
        }
        if(request.audience() == NotificationAudience.ACCOUNT){
            boolean active = accountRepository.findById(request.accountId())
                    .filter(account -> account.getStatus() == AccountStatus.ACTIVE)
                    .isPresent();
            if(!active){
                throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Active account not found");
            }
        }
        UUID announcementId = UUID.randomUUID();
        int inserted = announcementRepository.insertIfAbsent(
                announcementId,
                key,
                title,
                body,
                request.audience().name(),
                request.accountId(),
                request.deliveryMode().name()
        );
        // A concurrent request may have inserted the same key.
        if(inserted == 0){
            NotificationAnnouncement concurrent = announcementRepository.findByIdempotencyKey(key)
                    .orElseThrow(() -> new IllegalStateException("Announcement for idempotency key was not found"));
            return replayOrConflict(concurrent,request,title,body);
        }
        int recipientCount;
        if(request.audience() == NotificationAudience.ALL_ACTIVE){
            recipientCount = announcementRepository.snapshotAllActiveRecipients(announcementId);
        }else {
            recipientCount = announcementRepository.snapshotAccountRecipient(
                    announcementId,
                    request.accountId()
            );
            if(recipientCount != 1){
                throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Active account not found");
            }
        }
        auditService.record(
                caller,
                AuditAction.ADMIN_ANNOUNCEMENT_CREATED,
                request.accountId(),
                Map.of(
                        "announcementId", announcementId.toString(),
                        "audience", request.audience().name(),
                        "deliveryMode", request.deliveryMode().name(),
                        "recipientCount", recipientCount
                )
        );
        NotificationAnnouncement created = announcementRepository.findById(announcementId)
                .orElseThrow(() -> new IllegalStateException("Created announcement was not found"));

        return new CreateAnnouncementResponse(
                created.getId(),
                created.getStatus(),
                false
        );
    }

    @Transactional(readOnly = true)
    public AnnouncementStatusResponse getStatus(UUID announcementId){
        NotificationAnnouncement announcement = announcementRepository.findById(announcementId)
                .orElseThrow(() -> new ApiException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Announcement not found"
                ));
        return AnnouncementStatusResponse.from(announcement);
    }


    private String validateIdempotencyKey(String value) {
        if (value == null || !IDEMPOTENCY_KEY_PATTERN.matcher(value).matches()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Idempotency key must contain 1 to 128 letters, numbers, '.', '_', ':' or '-'");
        }
        return value;
    }

    private void validateAudience(
            NotificationAudience audience,
            UUID accountId
    ) {
        if (audience == NotificationAudience.ALL_ACTIVE && accountId != null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "accountId must be omitted for ALL_ACTIVE");
        }
        if (audience == NotificationAudience.ACCOUNT && accountId == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "accountId is required for ACCOUNT");
        }
    }

    private String validateText(
            String value,
            String field,
            int maxLength
    ) {
        if (value == null || value.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, field + " is required");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, field + " cannot exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    private CreateAnnouncementResponse replayOrConflict(
            NotificationAnnouncement existing,
            CreateAnnouncementRequest request,
            String title,
            String body
    ) {
        boolean sameRequest = existing.getTitle().equals(title) &&
                existing.getBody().equals(body) &&
                existing.getAudience() == request.audience() &&
                Objects.equals(existing.getTargetAccountId(), request.accountId()) &&
                existing.getDeliveryMode() == request.deliveryMode();

        if (!sameRequest) {
            throw new ApiException(ErrorCode.CONFLICT, "Idempotency key was already used for a different announcement");
        }
        return new CreateAnnouncementResponse(
                existing.getId(),
                existing.getStatus(),
                true
        );
    }
}

