package com.omcryfio.resource;

import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.resource.dto.PrepareDownloadResponse;
import com.omcryfio.resource.services.DownloadService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/files")
public class DownloadController {
    private final DownloadService downloadService;

    @GetMapping("/{resourceId}/download")
    public ResponseEntity<ApiResponse<PrepareDownloadResponse>> prepareDownload(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID resourceId
    ) {
        PrepareDownloadResponse result = downloadService.prepareDownload(currentSession.accountId(), resourceId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                                HttpStatus.OK.value(),
                                "DOWNLOAD_PREPARED",
                                "Download prepared successfully",
                                result
                        )
                );
    }
}
