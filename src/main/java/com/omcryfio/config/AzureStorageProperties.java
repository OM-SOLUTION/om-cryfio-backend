package com.omcryfio.config;

import com.azure.storage.common.StorageSharedKeyCredential;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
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
    private String accountName;
    private String accountKey;
    @NotBlank
    private String container;
    @NotBlank
    private String queueEndpoint;

    public boolean usesAccountKey() {
        return accountKey != null && !accountKey.isBlank();
    }

    public StorageSharedKeyCredential sharedKeyCredential() {
        if (accountName == null || accountName.isBlank()) {
            throw new IllegalStateException("storage.azure.account-name is required when storage.azure.account-key is set");
        }
        return new StorageSharedKeyCredential(accountName, accountKey);
    }
}
