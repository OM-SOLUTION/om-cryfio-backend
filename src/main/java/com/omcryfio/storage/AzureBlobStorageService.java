package com.omcryfio.storage;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.models.BlobProperties;
import com.azure.storage.blob.models.UserDelegationKey;
import com.azure.storage.blob.sas.BlobSasPermission;
import com.azure.storage.blob.sas.BlobServiceSasSignatureValues;
import com.azure.storage.common.sas.SasProtocol;
import com.omcryfio.config.AzureStorageProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
@ConditionalOnProperty(prefix = "omcryfio.azure", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class AzureBlobStorageService {
    private static final Duration DOWNLOAD_URL_TTL = Duration.ofMinutes(15);
    private static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(15);
    private final BlobServiceClient blobServiceClient;
    private final AzureStorageProperties azureStorageProperties;
    private final BlobContainerClient blobContainerClient;

    public BlobMetadata getMetadata(String blobName) {
        BlobClient blobClient = blobContainerClient.getBlobClient(blobName);
        BlobProperties properties = blobClient.getProperties();
        return new BlobMetadata(
                properties.getBlobSize(),
                properties.getETag()
        );
    }

    public void deleteBlob(String blobName) {
        BlobClient blobClient = blobContainerClient.getBlobClient(blobName);
        blobClient.deleteIfExists();
    }

    public PreparedDownload preparedDownload(String blobName) {
        BlobClient blobClient = blobContainerClient.getBlobClient(blobName);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime startsAt = now.minusMinutes(5);
        OffsetDateTime expiresAt = now.plus(DOWNLOAD_URL_TTL);


        BlobSasPermission permission = new BlobSasPermission().setReadPermission(true);
        BlobServiceSasSignatureValues sasValue = new BlobServiceSasSignatureValues(expiresAt, permission)
                .setStartTime(startsAt)
                .setProtocol(SasProtocol.HTTPS_ONLY);

        String sasToken = createSasToken(blobClient, sasValue, startsAt, expiresAt);

        return new PreparedDownload(
                blobClient.getBlobUrl() + "?" + sasToken,
                expiresAt.toInstant()
        );
    }

    public PreparedUpload preparedUpload(String blobName) {
        BlobClient blobClient = blobContainerClient.getBlobClient(blobName);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime startAt = now.minusMinutes(5);
        OffsetDateTime expiredAt = now.plus(UPLOAD_URL_TTL);


        BlobSasPermission permission = new BlobSasPermission()
                .setCreatePermission(true);

        BlobServiceSasSignatureValues sasValues = new BlobServiceSasSignatureValues(expiredAt, permission)
                .setStartTime(startAt)
                .setProtocol(SasProtocol.HTTPS_ONLY);

        String sasToken = createSasToken(blobClient, sasValues, startAt, expiredAt);
        return new PreparedUpload(
                blobClient.getBlobUrl() + "?" + sasToken,
                expiredAt.toInstant()
        );
    }

    private String createSasToken(
            BlobClient blobClient,
            BlobServiceSasSignatureValues sasValues,
            OffsetDateTime startsAt,
            OffsetDateTime expiresAt
    ) {
        if (azureStorageProperties.usesAccountKey()) {
            return blobClient.generateSas(sasValues);
        }
        UserDelegationKey delegationKey = blobServiceClient.getUserDelegationKey(startsAt, expiresAt);
        return blobClient.generateUserDelegationSas(sasValues, delegationKey);
    }

    public record BlobMetadata(
            long sizeBytes,
            String eTag
    ) {
    }

    public record PreparedDownload(
            String downloadUrl,
            Instant expiresAt
    ) {
    }

    public record PreparedUpload(
            String uploadUrl,
            Instant expiresAt
    ) {
    }
}
