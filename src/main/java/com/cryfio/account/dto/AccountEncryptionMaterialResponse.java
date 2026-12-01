package com.cryfio.account.dto;

import com.cryfio.account.registration.dto.UploadEncryptionMaterialRequest;

public record AccountEncryptionMaterialResponse(
        short schemaVersion,
        EncryptionIdentity encryptionIdentity,
        PrivateKeyBackup privateKeyBackup
) {
    public record EncryptionIdentity(
            String algorithm,
            String publicKey
    ){}
    public record PrivateKeyBackup(
            short version,
            String algorithm,
            String publicKey,
            Kdf kdf,
            Cipher cipher
    ){}
    public record Kdf(
            String algorithm,
            String salt,
            int memoryKiB,
            int iterations,
            int parallelism,
            int outputBytes
    ) {}

    public record Cipher(
            String algorithm,
            String nonce,
            String ciphertext,
            String tag
    ) {}
}
