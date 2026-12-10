package com.omcryfio.resource.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CompleteUploadRequest(
        @NotNull(message = "Upload parts are required")
        @Size(max=10_000,message = "An upload cannot have more than 10,000 parts")
        List<@NotNull(message = "Upload part is required") @Valid CompletedUploadRequest> parts
) {
    public record CompletedUploadRequest(
            @Min(1)
            int partNumber,
            @NotBlank
            String eTag
    ){}
}
