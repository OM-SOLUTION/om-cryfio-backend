package com.omcryfio.resource;

import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.resource.dto.RecycleBinFileResponse;
import com.omcryfio.resource.services.RecycleBinService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/files")
public class RecycleBinController {
    private final RecycleBinService recycleBinService;

    @DeleteMapping("/{resourceId}")
    public ResponseEntity<ApiResponse<Void>> moveToRecycleBin(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID resourceId
    ){
        recycleBinService.moveFileToBin(currentSession.accountId(),resourceId);
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "FILE_MOVED_TO_RECYCLE_BIN",
                "File moved to the Recycle Bin",
                null
        ));
    }

    @GetMapping("/recycle-bin")
    public ResponseEntity<ApiResponse<List<RecycleBinFileResponse>>> listFiles(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ){
        Slice<RecycleBinFileResponse> result = recycleBinService.listFiles(
                currentSession.accountId(),
                page,
                size
        );

        return ResponseEntity.ok()
                .header("X-Page",Integer.toString(result.getNumber()))
                .header("X-Page-Size",Integer.toString(result.getSize()))
                .header("X-Has-Next",Boolean.toString(result.hasNext()))
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "RECYCLE_BIN_FILES_RETRIEVED",
                        "Recycle Bin files retrieved successfully",
                        result.getContent()
                ));

    }

    @PostMapping("/{resourceId}/restore")
    public ResponseEntity<ApiResponse<Void>> restoreFile(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID resourceId
    ){
        recycleBinService.restoreFile(currentSession.accountId(),resourceId);
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "FILE_RESTORED",
                "File restored successfully",
                null
        ));
    }

    @DeleteMapping("/{resourceId}/permanent")
    public ResponseEntity<ApiResponse<Void>> requestPermanentDeletion(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID resourceId
    ){
        recycleBinService.requestPermanentDeletion(currentSession.accountId(),resourceId);
        return ResponseEntity.accepted().body(ApiResponse.success(
                HttpStatus.ACCEPTED.value(),
                "FILE_PURGE_REQUESTED",
                "Permanent file deletion has been requested",
                null
        ));
    }
}
