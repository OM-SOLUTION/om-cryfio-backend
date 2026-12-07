package com.omcryfio.resource.domain;

import com.omcryfio.account.domain.Account;
import com.omcryfio.resource.domain.enums.ResourceType;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Getter
@Entity
@Table(name = "resources")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Resource {
    public static final Duration RECYCLE_BIN_RETENTION = Duration.ofDays(7);
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 16)
    private ResourceType resourceType;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "file_extension", length = 255)
    private String fileExtension;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_folder_id")
    private Resource parentFolder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_account_id", nullable = false)
    private Account owner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_account_id", nullable = false)
    private Account createdBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "modified_by_account_id", nullable = false)
    private Account modifiedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "purge_started_at")
    private Instant purgeStartedAt;

    @Column(name = "purge_last_attempt_at")
    private Instant purgeLastAttemptAt;

    @Version
    @Column(name = "lock_version", nullable = false)
    private long lockVersion;

    private Resource(
            ResourceType resourceType,
            Account owner,
            Account createdBy,
            Resource parentFolder,
            String name,
            String fileExtension
    ) {
        this.resourceType = resourceType;
        this.owner = Objects.requireNonNull(owner, "Owner is required");
        this.createdBy = Objects.requireNonNull(createdBy, "Owner is required");
        this.modifiedBy  = createdBy;
        this.parentFolder = parentFolder;
        this.name = normalizeName(name);
        this.fileExtension = fileExtension;
    }

    public static Resource createFolder(Account owner, Resource parentFolder, String name) {
        return new Resource(ResourceType.FOLDER, owner, owner, parentFolder, name,null);
    }

    public static Resource createFile(Account owner, Account createdBy,Resource parentFolder, String name, String fileExtension) {
        return new Resource(ResourceType.FILE, owner, createdBy, parentFolder, name, normalizeFileExtension(fileExtension));
    }

    public void rename(String newName,Account modifiedBy){
        String normalizedName = normalizeName(newName);
        this.name = normalizedName;
        this.modifiedBy = Objects.requireNonNull(modifiedBy,"Modifier is required");
        if(this.resourceType == ResourceType.FILE){
            this.fileExtension = extractFileExtension(normalizedName);
        }
    }

    public void moveTo(Resource newParentFolder,Account modifiedBy){
        if(newParentFolder != null && newParentFolder.getResourceType() != ResourceType.FOLDER){
            throw new IllegalArgumentException("The destination must be a folder");
        }
        this.parentFolder = newParentFolder;
        this.modifiedBy = Objects.requireNonNull(modifiedBy,"Modifier is required");
    }

    public static String extractFileExtension(String fileName){
        Objects.requireNonNull(fileName,"File name is required");
        String normalizedName = fileName.trim();
        int finalDot = normalizedName.lastIndexOf('.');
        if(finalDot <= 0 || finalDot == normalizedName.length() -1)
            return null;
        return normalizedName.substring(finalDot+1).toLowerCase(Locale.ROOT);
    }

    public boolean isInRecycleBin(){
        return deletedAt != null;
    }

    public void moveToRecycleBin(Instant deletedAt){
        if(resourceType != ResourceType.FILE){
            throw new IllegalStateException("Only files can be moved to the Recycle Bin");
        }
        if(isInRecycleBin()){
            throw new IllegalStateException("File is already in the Recycle Bin");
        }
        this.deletedAt = Objects.requireNonNull(deletedAt,"Deletion time is required");
    }

    public void restoreFromRecycleBin(){
        if(!isInRecycleBin()){
            throw new IllegalStateException("File is not in the Recycle Bin");
        }
        if(purgeStartedAt != null){
            throw new IllegalStateException("File purge has already started");
        }
        this.deletedAt = null;
    }

    public void startPurge(Instant now){
        Objects.requireNonNull(now,"Purge time is required");
        if(!isInRecycleBin()){
            throw new IllegalStateException("File is not in the Recycle Bin");
        }

        if(purgeStartedAt != null){
            throw new IllegalStateException("File purge has already started");
        }

        if(now.isBefore(deletedAt.plus(RECYCLE_BIN_RETENTION))){
            throw new IllegalStateException("Recycle Bin retention has not expired");
        }

        this.purgeStartedAt = now;

    }

    public void startPurgeImmediately(Instant now){
        Objects.requireNonNull(now,"Purge time is required");
        if(!isInRecycleBin()){
            throw new IllegalArgumentException("File is not in the Recycle Bin");
        }
        if(purgeStartedAt != null){
            throw new IllegalArgumentException("File purge has already started");
        }
        this.purgeStartedAt = now;
    }

    public void recordPurgeAttempt(Instant attemptAt){
        if(purgeStartedAt == null){
            throw new IllegalStateException("File purge has not started");
        }
        this.purgeLastAttemptAt = Objects.requireNonNull(attemptAt,"Purge attempt time is required");
    }
    private static String normalizeName(String name) {
        if (name == null) {
            throw new IllegalArgumentException("Folder name is required");
        }

        String normalized = name.trim();

        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Folder name cannot be blank");
        }

        if (normalized.length() > 255) {
            throw new IllegalArgumentException("Folder name cannot exceed 255 characters");
        }

        return normalized;
    }
    private static String normalizeFileExtension(String fileExtension) {
        if(fileExtension == null || fileExtension.isBlank()) {
            return null;
        }
        String normalized =  fileExtension.trim().toLowerCase(Locale.ROOT);
        if(normalized.isEmpty() || normalized.length() > 255) {
            throw new IllegalArgumentException("Folder file extension cannot be blank");
        }
        return normalized;
    }

    @PrePersist
    private void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    private void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
