package com.omcryfio.resource;

import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.dto.*;
import com.omcryfio.resource.services.UploadService;
import com.omcryfio.resource.services.UploadStatusService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/uploads")
public class UploadController {
    private final UploadService uploadService;
    private final UploadStatusService uploadStatusService;

    @PostMapping
    public ResponseEntity<ApiResponse<InitializeUploadResponse>> initializeUpload(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @Valid @RequestBody InitializeUploadRequest request
    ) {
        InitializeUploadResponse result = uploadService.initializeUpload(
                currentSession.accountId(),
                request
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.CREATED.value(),
                        "UPLOAD_INITIALIZED",
                        "Upload initialized successfully",
                        result
                ));
    }
    @GetMapping("/{versionId}")
    public ResponseEntity<ApiResponse<UploadStatusResponse>> getUploadStatus(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID versionId
    ){
        UploadStatusResponse result = uploadStatusService.getStatus(currentSession.accountId(),versionId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "UPLOAD_STATUS_RETRIEVED",
                        "Upload status retrieved successfully",
                        result
                ));
    }
    @PostMapping("/{versionId}/complete")
    public ResponseEntity<ApiResponse<CompleteUploadResponse>> completeUpload(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID versionId
    ) {
        CompleteUploadResponse result = uploadService.completeUpload(
                currentSession.accountId(),
                versionId
        );
        if(result.status() == FileVersionStatus.ACTIVE){
            return ResponseEntity.ok(
                    ApiResponse.success(
                            HttpStatus.OK.value(),
                            "UPLOAD_COMPLETED",
                            "Upload completed successfully",
                            result
                    )
            );
        }
        return ResponseEntity.accepted().body(

                ApiResponse.success(
                        HttpStatus.ACCEPTED.value(),
                        "UPLOAD_VERIFYING",
                        "Upload verification is in progress",
                        result
                )
        );


    }

    @PostMapping("/{versionId}/heartbeat")
    public ResponseEntity<ApiResponse<UploadHeartbeatResponse>> heartbeat(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID versionId
    ) {
        UploadHeartbeatResponse result = uploadService.recordHeartBeat(
                currentSession.accountId(),
                versionId
        );
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "UPLOAD_HEARTBEAT_RECORDED",
                "Upload activity recorded successfully",
                result
        ));
    }

    @PostMapping("/{versionId}/urls/refresh")
    public ResponseEntity<ApiResponse<InitializeUploadResponse>> renewUploadUrls(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID versionId
    ){
        InitializeUploadResponse result = uploadService.renewUploadUrls(
                currentSession.accountId(),
                versionId
        );
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "UPLOAD_URLS_REFRESHED",
                        "Upload URLs refreshed successfully",
                        result
                ));
    }


}
