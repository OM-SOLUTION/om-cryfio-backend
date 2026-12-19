package com.omcryfio.admin.services;

import com.omcryfio.admin.dto.AdminAuditEventResponse;
import com.omcryfio.admin.dto.AdminPageResponse;
import com.omcryfio.audit.AuditAction;
import com.omcryfio.audit.AuditEventRepository;
import com.omcryfio.audit.AuditEventSpecifications;
import com.omcryfio.audit.AuditResult;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminAuditService {
    public static final int MAX_PAGE_SIZE = 100;

    private final AuditEventRepository auditEventRepository;

    @Transactional(readOnly = true)
    public AdminPageResponse<AdminAuditEventResponse> search(
            AuditAction action,
            String keyName,
            String actingUser,
            UUID targetAccountId,
            AuditResult result,
            Instant from,
            Instant to,
            int page,
            int size
    ) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "page must be 0 or more and size between 1 and " + MAX_PAGE_SIZE);
        }

        if (from != null && to != null && !from.isBefore(to)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "from must be before to");
        }

        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("occurredAt"),
                        Sort.Order.desc("id")
                )
        );
        return AdminPageResponse.of(
                auditEventRepository.findAll(
                        AuditEventSpecifications.matching(
                                action,
                                blankToNull(keyName),
                                blankToNull(actingUser),
                                targetAccountId,
                                result,
                                from,
                                to
                        ),
                        pageable
                ).map(AdminAuditEventResponse::from)
        );
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
