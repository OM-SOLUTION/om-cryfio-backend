package com.omcryfio.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Component
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
@Validated
@ConfigurationProperties(prefix = "storage.azure")
public class AzureStorageProperties {
    @NotBlank
    private String endpoint;
    @NotBlank
    private String container;
    @NotBlank
    private String queueEndpoint;
}
