package com.omcryfio.resource;

import com.omcryfio.authentication.session.AuthenticatedSession;
import com.omcryfio.common.api.ApiResponse;
import com.omcryfio.resource.dto.*;
import com.omcryfio.resource.services.BrowseResourceService;
import com.omcryfio.resource.services.MoveResourceService;
import com.omcryfio.resource.services.RenameResourceService;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/resources")
public class BrowseResourceController {
    private final BrowseResourceService browseResourceService;
    private final RenameResourceService renameResourceService;
    private final MoveResourceService moveResourceService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<BrowseResourceResponse>>> browse(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @RequestParam(required = false) UUID parentFolderId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        Slice<BrowseResourceResponse> result = browseResourceService.browse(
                currentSession.accountId(),
                parentFolderId,
                page,
                size
        );
        return ResponseEntity.ok()
                .header("X-Page", Integer.toString(result.getNumber()))
                .header("X-Page-Size", Integer.toString(result.getSize()))
                .header("X-Has-Next", Boolean.toString(result.hasNext()))
                .body(ApiResponse.success(
                        HttpStatus.OK.value(),
                        "RESOURCES_RETRIEVED",
                        "Resources retrieved successfully",
                        result.getContent()
                ));


    }

    @PatchMapping("/{resourceId}/name")
    public ResponseEntity<ApiResponse<RenameResourceResponse>> rename(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID resourceId,
            @Valid @RequestBody RenameResourceRequest request
    ) {
        RenameResourceResponse result = renameResourceService.rename(currentSession.accountId(), resourceId, request);
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "RESOURCE_RENAMED",
                "Resource renamed successfully",
                result
        ));
    }

    @PatchMapping("/{resourceId}/parent")
    public ResponseEntity<ApiResponse<MoveResourceResponse>> move(
            @AuthenticationPrincipal AuthenticatedSession currentSession,
            @PathVariable UUID resourceId,
            @RequestBody MoveResourceRequest request
    ) {
        MoveResourceResponse result = moveResourceService.move(currentSession.accountId(), resourceId, request);
        return ResponseEntity.ok(ApiResponse.success(
                HttpStatus.OK.value(),
                "RESOURCE_MOVED",
                "Resource moved successfully",
                result
        ));
    }
}
