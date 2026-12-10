package com.omcryfio.storage;


import com.omcryfio.config.GarageStorageProperties;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.*;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GarageUploadUrlService {

    public static final long MULTIPART_PART_SIZE_BYTES = 16L * 1024L * 1024L;
    private static final Duration UPLOAD_URL_TTL = Duration.ofMinutes(15);
    private static final Duration DOWNLOAD_URL_TTL = Duration.ofMinutes(15);
    private static final int MAX_MULTIPART_PARTS = 10_000;

    private final S3Client garageS3Client;
    private final S3Presigner garageS3Presigner;
    private final GarageStorageProperties garageStorageProperties;


    public PreparedUpload prepareUpload(String storageObjectKey, long encryptedSizeBytes) {
        if (encryptedSizeBytes <= 0) {
            throw new IllegalArgumentException("Encrypted size must be greater than zero");
        }

        long partCount = ((encryptedSizeBytes - 1) / MULTIPART_PART_SIZE_BYTES) + 1;
        if (partCount > MAX_MULTIPART_PARTS) {
            throw new IllegalArgumentException("Encrypted upload requires more than 10,000 parts");
        }

        if (encryptedSizeBytes <= MULTIPART_PART_SIZE_BYTES) {
            return prepareSinglePartUpload(storageObjectKey, encryptedSizeBytes);
        }

        return prepareMultipartUpload(storageObjectKey, encryptedSizeBytes);
    }

    public Optional<Instant> findLatestCompletedPartTime(String storageObjectKey, String multipartUploadId) {
        ListPartsRequest request = ListPartsRequest.builder()
                .bucket(garageStorageProperties.getBucket())
                .key(storageObjectKey)
                .uploadId(multipartUploadId)
                .build();

        return garageS3Client.listPartsPaginator(request)
                .parts()
                .stream()
                .map(part -> {
                    if (part.lastModified() == null) {
                        throw new IllegalStateException("Storage returned a multipart part without a modification time");
                    }
                    return part.lastModified();
                })
                .max(Instant::compareTo);
    }
    private PreparedUpload prepareMultipartUpload(
            String storageObjectKey,
            long encryptedSizeBytes
    ) {
        CreateMultipartUploadResponse multipartUpload = garageS3Client.createMultipartUpload(
                CreateMultipartUploadRequest.builder()
                        .bucket(garageStorageProperties.getBucket())
                        .key(storageObjectKey)
                        .build()
        );

        String uploadId = multipartUpload.uploadId();

        if (uploadId == null || uploadId.isBlank()) {
            throw new IllegalStateException("Garage did not return a multipart upload ID");
        }

        try {
            return presignMultipartParts(storageObjectKey,encryptedSizeBytes,uploadId);
        } catch (RuntimeException exception) {
            try {
                abortMultipartUpload(storageObjectKey, uploadId);
            } catch (RuntimeException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }
    /**
     * Issues new URLs for the existing upload. It does not create or abort a multipart upload.
     */
    public PreparedUpload renewUploadUrls(
            String storageObjectKey,
            long encryptedSizeBytes,
            String multipartUploadId
    ){
        if(encryptedSizeBytes <= 0){
            throw new IllegalArgumentException("Encrypted size must be greater than zero");
        }
        long partCount = ((encryptedSizeBytes - 1) / MULTIPART_PART_SIZE_BYTES +1);

        if(partCount > MAX_MULTIPART_PARTS){
            throw new IllegalArgumentException("Encrypted upload requires more than 10,000 parts");
        }
        if(multipartUploadId == null){
            if(encryptedSizeBytes > MULTIPART_PART_SIZE_BYTES){
                throw new IllegalStateException("Multipart upload ID is missing");
            }
            return prepareSinglePartUpload(storageObjectKey,encryptedSizeBytes);
        }
        if(multipartUploadId.isBlank() || encryptedSizeBytes <= MULTIPART_PART_SIZE_BYTES){
            throw new IllegalStateException("Multipart upload information is invalid");

        }
        return presignMultipartParts(
                storageObjectKey,
                encryptedSizeBytes,
                multipartUploadId
        );
    }
    private PreparedUpload presignMultipartParts(
            String storageObjectKey,
            long encryptedSizeBytes,
            String uploadId
    ){
        int partCount = Math.toIntExact(((encryptedSizeBytes - 1) / MULTIPART_PART_SIZE_BYTES) + 1);

        List<UploadPartUrl> uploadParts = new ArrayList<>(partCount);
        Instant firstUrlExpiresAt = null;
        Instant lastUrlExpiresAt = null;

        for (int partNumber = 1; partNumber <= partCount; partNumber++) {
            long expectedSizeBytes = expectedPartSize(encryptedSizeBytes,partNumber);

            UploadPartRequest uploadPartRequest = UploadPartRequest.builder()
                    .bucket(garageStorageProperties.getBucket())
                    .key(storageObjectKey)
                    .uploadId(uploadId)
                    .partNumber(partNumber)
                    .build();

            PresignedUploadPartRequest presignedRequest =
                    garageS3Presigner.presignUploadPart(
                            UploadPartPresignRequest.builder()
                                    .signatureDuration(UPLOAD_URL_TTL)
                                    .uploadPartRequest(uploadPartRequest)
                                    .build()
                    );

            Instant partExpiresAt = presignedRequest.expiration();

            if (firstUrlExpiresAt == null || partExpiresAt.isBefore(firstUrlExpiresAt)) {
                firstUrlExpiresAt = partExpiresAt;
            }

            if (lastUrlExpiresAt == null || partExpiresAt.isAfter(lastUrlExpiresAt)) {
                lastUrlExpiresAt = partExpiresAt;
            }

            uploadParts.add(new UploadPartUrl(
                    partNumber,
                    expectedSizeBytes,
                    presignedRequest.url().toString()
            ));
        }
        if(firstUrlExpiresAt == null){
            throw new IllegalStateException("No multipart URLs were generated");
        }
        return new PreparedUpload(
                true,
                uploadId,
                firstUrlExpiresAt,
                lastUrlExpiresAt,
                List.copyOf(uploadParts)
        );

    }
    public void completeMultipartUpload(
            String storageObjectKey,
            String multipartUploadId,
            List<CompletedUploadPart> uploadedParts
    ) {
        List<CompletedPart> completedParts = uploadedParts.stream()
                .map(part -> CompletedPart.builder()
                        .partNumber(part.partNumber())
                        .eTag(part.eTag())
                        .build()
                ).toList();

        garageS3Client.completeMultipartUpload(
                CompleteMultipartUploadRequest.builder()
                        .bucket(garageStorageProperties.getBucket())
                        .key(storageObjectKey)
                        .uploadId(multipartUploadId)
                        .multipartUpload(CompletedMultipartUpload.builder().parts(completedParts).build())
                        .build()
        );
    }
    public boolean matchesExpectedObject(String storageObjectKey,long expectedSizeBytes,byte[] expectedSha256) {
        HeadObjectResponse metadata = garageS3Client.headObject(
                HeadObjectRequest.builder()
                        .bucket(garageStorageProperties.getBucket())
                        .key(storageObjectKey)
                        .build()
        );
        if(metadata.contentLength() == null || metadata.contentLength() != expectedSizeBytes){
         return false;
        }
        try{
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            try(ResponseInputStream<?> objectStream = garageS3Client.getObject(GetObjectRequest.builder()
                    .bucket(garageStorageProperties.getBucket())
                    .key(storageObjectKey)
                    .build())
            ){
                byte[] buffer = new byte[8192];
                int read;
                while((read = objectStream.read(buffer)) != -1){
                    sha256.update(buffer, 0, read);
                }
            }
            return MessageDigest.isEqual(expectedSha256,sha256.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read uploaded ciphertext from Garage", exception);
        }
    }
    public void abortMultipartUpload(String storageObjectKey,String uploadId){
        garageS3Client.abortMultipartUpload(
                AbortMultipartUploadRequest.builder()
                        .bucket(garageStorageProperties.getBucket())
                        .key(storageObjectKey)
                        .uploadId(uploadId)
                        .build()
        );
    }
    public void copyObject(String sourceObjectKey,String destinationObjectKey){
        String bucket = garageStorageProperties.getBucket();

        garageS3Client.copyObject(
                CopyObjectRequest.builder()
                        .sourceBucket(bucket)
                        .sourceKey(sourceObjectKey)
                        .destinationBucket(bucket)
                        .destinationKey(destinationObjectKey)
                        .build()
        );
    }
    public void deleteObject(String storageObjectKey){
        garageS3Client.deleteObject(DeleteObjectRequest.builder()
                        .bucket(garageStorageProperties.getBucket())
                        .key(storageObjectKey)
                        .build()
        );
    }
    private PreparedUpload prepareSinglePartUpload(
            String storageObjectKey,
            long encryptedSizeBytes
    ) {
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(garageStorageProperties.getBucket())
                .key(storageObjectKey)
                .build();

        PresignedPutObjectRequest presignedRequest = garageS3Presigner.presignPutObject(
                PutObjectPresignRequest.builder()
                        .signatureDuration(UPLOAD_URL_TTL)
                        .putObjectRequest(putObjectRequest)
                        .build()
        );

        Instant expiresAt = presignedRequest.expiration();

        return new PreparedUpload(
                false,
                null,
                expiresAt,
                expiresAt,
                List.of(new UploadPartUrl(1, encryptedSizeBytes, presignedRequest.url().toString()))
        );
    }

    public PreparedDownload preparedDownload(String storageObjectKey) {
        Instant expiresAt = Instant.now().plus(UPLOAD_URL_TTL);
        GetObjectRequest getObjectRequest = GetObjectRequest.builder()
                .bucket(garageStorageProperties.getBucket())
                .key(storageObjectKey)
                .build();
        PresignedGetObjectRequest presignedGetObjectRequest = garageS3Presigner.presignGetObject(
                GetObjectPresignRequest.builder()
                        .signatureDuration(DOWNLOAD_URL_TTL)
                        .getObjectRequest(getObjectRequest)
                        .build());
        return new PreparedDownload(
                presignedGetObjectRequest.url().toString(),
                expiresAt
        );
    }
    private static long expectedPartSize(long encryptedSizeBytes, int partNumber) {
        long bytesBeforePart = (long) (partNumber - 1) * MULTIPART_PART_SIZE_BYTES;

        return Math.min(MULTIPART_PART_SIZE_BYTES, encryptedSizeBytes - bytesBeforePart);
    }

    public record PreparedUpload(
            boolean multipart,
            String multipartUploadId,
            Instant firstUrlExpiresAt,
            Instant lastUrlExpiresAt,
            List<UploadPartUrl> uploadParts
    ) {}

    public record UploadPartUrl(
            int partNumber,
            long expectedSizeBytes,
            String uploadUrl
    ) {}
    public record CompletedUploadPart(
            int partNumber,
            String eTag
    ){}
    public record PreparedDownload(
            String downloadUrl,
            Instant expiresAt
    ){}
}