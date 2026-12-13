package com.omcryfio.config;

import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
public class AzureStorageConfiguration {

    @Bean
    public BlobServiceClient blobServiceClient(AzureStorageProperties properties) {
        BlobServiceClientBuilder builder = new BlobServiceClientBuilder()
                .endpoint(properties.getEndpoint())
                .serviceVersion(BlobServiceVersion.V2026_04_06);
        if (properties.usesAccountKey()) {
            builder.credential(properties.sharedKeyCredential());
        } else {
            builder.credential(new DefaultAzureCredentialBuilder().build());
        }
        return builder.buildClient();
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
