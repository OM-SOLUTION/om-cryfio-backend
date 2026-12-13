package com.omcryfio.config;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class AzureStorageConfiguration {

    @Bean
    public BlobServiceClient blobServiceClient(AzureStorageProperties properties) {
        return new BlobServiceClientBuilder()
                .endpoint(properties.getEndpoint())
                .credential(new DefaultAzureCredentialBuilder().build())
                .serviceVersion(BlobServiceVersion.V2026_04_06)
                .buildClient();
    }

    @Bean
    public BlobContainerClient blobContainerClient(
            BlobServiceClient blobServiceClient,
            AzureStorageProperties properties
    ) {
        return blobServiceClient.getBlobContainerClient(
                properties.getContainer()
        );
    }
}
