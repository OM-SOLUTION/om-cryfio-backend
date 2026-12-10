package com.omcryfio.resource.dto;

import java.util.UUID;

public record MoveResourceRequest(
        // parentFolderId: null means move to the root.
        UUID parentFolderId
) {}

