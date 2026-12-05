package com.omcryfio.resource.domain;

import com.omcryfio.account.domain.Account;
import com.omcryfio.resource.domain.enums.FileVersionStatus;
import com.omcryfio.resource.domain.enums.ResourceType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "file_versions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FileVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private FileVersionStatus status;

    @Column(name = "storage_object_key", nullable = false, length = 255)
    private String storageObjectKey;

    @Column(name = "multipart_upload_id", length = 512)
    private String multipartUploadId;

    @Column(name = "upload_url_expires_at", nullable = false)
    private Instant uploadUrlExpiresAt;

    @Column(name = "last_client_activity_at", nullable = false)
    private Instant lastClientActivityAt;

    @Column(name = "upload_url_expiry_tracked", nullable = false)
    private boolean uploadUrlExpiryTracked;

    @Column(name = "last_cleanup_attempt_at")
    private Instant lastCleanupAttemptAt;

    @Column(name = "plaintext_size_bytes", nullable = false)
    private long plaintextSizeBytes;

    @Column(name = "encrypted_size_bytes", nullable = false)
    private long encryptedSizeBytes;

    @Column(name = "ciphertext_sha256", nullable = false)
    private byte[] ciphertextSha256;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by_account_id", nullable = false)
    private Account uploadedBy;



    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Version
    @Column(name = "lock_version", nullable = false)
    private long lockVersion;

    private FileVersion(
            Resource resource,
            int versionNumber,
            String storageObjectKey,
            Instant uploadUrlExpiresAt,
            long plaintextSizeBytes,
            long encryptedSizeBytes,
            byte[] ciphertextSha256,
            int chunkCount,
            Account uploadedBy
    ) {
        if (resource.getResourceType() != ResourceType.FILE) {
            throw new IllegalArgumentException("A version can only belong to a file");
        }

        if (versionNumber < 1) {
            throw new IllegalArgumentException("Version number must be at least 1");
        }

        if (storageObjectKey == null ||
                storageObjectKey.isBlank() ||
                storageObjectKey.length() > 255
        ) {
            throw new IllegalArgumentException("Storage object key is invalid");
        }

        if (plaintextSizeBytes < 0) {
            throw new IllegalArgumentException("Plaintext size cannot be negative");
        }

        if (encryptedSizeBytes <= 0) {
            throw new IllegalArgumentException("Encrypted size must be greater than zero");
        }

        if (ciphertextSha256 == null
                || ciphertextSha256.length != 32) {
            throw new IllegalArgumentException("Ciphertext SHA-256 must contain exactly 32 bytes");
        }

        if (chunkCount < 1) {
            throw new IllegalArgumentException("Chunk count must be at least 1");
        }

        this.resource = Objects.requireNonNull(resource, "Resource is required");
        this.versionNumber = versionNumber;
        this.status = FileVersionStatus.PENDING_UPLOAD;
        this.storageObjectKey = storageObjectKey;
        this.uploadUrlExpiresAt = Objects.requireNonNull(uploadUrlExpiresAt, "Upload URL expiry is required");
        this.uploadUrlExpiryTracked = true;
        this.plaintextSizeBytes = plaintextSizeBytes;
        this.encryptedSizeBytes = encryptedSizeBytes;
        this.ciphertextSha256 = ciphertextSha256;
        this.chunkCount = chunkCount;
        this.uploadedBy = Objects.requireNonNull(uploadedBy, "Uploader is required");
    }

    public static FileVersion createPending(
            Resource resource,
            int versionNumber,
            String storageObjectKey,
            Instant uploadUrlExpiresAt,
            long plaintextSizeBytes,
            long encryptedSizeBytes,
            byte[] ciphertextSha256,
            int chunkCount,
            Account uploadedBy
    ) {
        return new FileVersion(
                resource,
                versionNumber,
                storageObjectKey,
                uploadUrlExpiresAt,
                plaintextSizeBytes,
                encryptedSizeBytes,
                ciphertextSha256,
                chunkCount,
                uploadedBy
        );
    }

    public void setMultipartUploadId(String multipartUploadId) {
        if (multipartUploadId == null || multipartUploadId.isBlank()) {
            throw new IllegalArgumentException("Multipart upload ID is required");
        }

        if (this.multipartUploadId != null) {
            throw new IllegalStateException("Multipart upload ID is already set");
        }

        this.multipartUploadId = multipartUploadId;
    }

    public void activate(Instant activatedAt) {
        if (this.status != FileVersionStatus.PENDING_UPLOAD) {
            throw new IllegalStateException("Only a pending upload can be activated");
        }

        this.status = FileVersionStatus.ACTIVE;
        this.activatedAt = Objects.requireNonNull(activatedAt, "Activation time is required");
    }

    public void activateFinalCopy(String finalObjectKey, Instant activatedAt) {
        if (this.status != FileVersionStatus.PENDING_UPLOAD) {
            throw new IllegalArgumentException("Only a pending upload can be activated");
        }
        if (finalObjectKey == null || finalObjectKey.isBlank() || finalObjectKey.length() > 255) {
            throw new IllegalArgumentException("Final storage object key is invalid");
        }
        Instant activationTime = Objects.requireNonNull(activatedAt, "Activation time is required");
        this.storageObjectKey = finalObjectKey;
        this.status = FileVersionStatus.ACTIVE;
        this.activatedAt = activationTime;
    }

    public void markForCleanup() {
        if (this.status != FileVersionStatus.PENDING_UPLOAD) {
            throw new IllegalStateException("Only pending uploads can be marked for cleanup");
        }
        if (!this.uploadUrlExpiryTracked) {
            throw new IllegalStateException("Upload URL expiry is not tracked");
        }
        this.status = FileVersionStatus.CLEANUP_PENDING;
    }

    public void recordClientActivity(Instant activatedAt) {
        if (this.status != FileVersionStatus.PENDING_UPLOAD)
            throw new IllegalStateException("Only pending uploads can record client activity");
        Instant newActivityAt = Objects.requireNonNull(activatedAt, "Activity time is required");
        if (this.lastClientActivityAt == null || newActivityAt.isAfter(this.lastClientActivityAt))
            this.lastClientActivityAt = newActivityAt;

    }

    public void recordIssueUploadUrls(Instant lastUrlExpiresAt, Instant activityAt) {
        if (this.status != FileVersionStatus.PENDING_UPLOAD) {
            throw new IllegalStateException("Only pending uploads can receive new URLs");
        }
        Instant newExpiry = Objects.requireNonNull(lastUrlExpiresAt, "Upload URL expiry is required");
        Instant activityTime = Objects.requireNonNull(activityAt, "Activity time is required");

        if (newExpiry.isAfter(this.uploadUrlExpiresAt)) {
            this.uploadUrlExpiresAt = newExpiry;
        }
        recordClientActivity(activityTime);


    }

    public void recordCleanupAttempt(Instant attemptAt) {
        if (this.status != FileVersionStatus.CLEANUP_PENDING || !this.uploadUrlExpiryTracked) {
            throw new IllegalStateException("Upload is not eligible for a cleanup attempt");
        }
        Instant newAttemptAt = Objects.requireNonNull(attemptAt, "Cleanup attempt time is required");
        if (this.lastCleanupAttemptAt == null || newAttemptAt.isAfter(this.lastCleanupAttemptAt)) {
            this.lastCleanupAttemptAt = newAttemptAt;
        }
    }

    public void markCleaned(){
        if(this.status != FileVersionStatus.CLEANUP_PENDING){
            throw new IllegalArgumentException("Only uploads pending cleanup can be marked as cleaned");
        }
        this.status = FileVersionStatus.CLEANED;
    }

    @PrePersist
    private void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.lastClientActivityAt = now;
    }
}