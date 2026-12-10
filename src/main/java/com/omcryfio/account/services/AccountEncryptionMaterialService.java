package com.omcryfio.account.services;

import com.omcryfio.account.domain.AccountEncryptionMaterial;
import com.omcryfio.account.dto.AccountEncryptionMaterialResponse;
import com.omcryfio.account.repository.AccountEncryptionMaterialRepository;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Base64;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountEncryptionMaterialService {

    private final AccountEncryptionMaterialRepository encryptionMaterialRepository;

    @Transactional(readOnly = true)
    public AccountEncryptionMaterialResponse getForAccount(UUID accountId){
        AccountEncryptionMaterial material = encryptionMaterialRepository.findById(accountId)
                .orElseThrow(()->new ApiException(ErrorCode.RESOURCE_NOT_FOUND,"Encryption material was not found"));
        return new AccountEncryptionMaterialResponse(
                material.getSchemaVersion(),
                new AccountEncryptionMaterialResponse.EncryptionIdentity(
                        material.getIdentityAlgorithm(),
                        encode(material.getIdentityPublicKey())
                ),
                new AccountEncryptionMaterialResponse.PrivateKeyBackup(
                        material.getBackupVersion(),
                        material.getBackupAlgorithm(),
                        encode(material.getBackupPublicKey()),
                        new AccountEncryptionMaterialResponse.Kdf(
                                material.getKdfAlgorithm(),
                                encode(material.getKdfSalt()),
                                material.getKdfMemoryKiB(),
                                material.getKdfIterations(),
                                material.getKdfParallelism(),
                                material.getKdfOutputBytes()
                        ),
                        new AccountEncryptionMaterialResponse.Cipher(
                                material.getCipherAlgorithm(),
                                encode(material.getCipherNonce()),
                                encode(material.getCipherCiphertext()),
                                encode(material.getCipherTag())
                        )
                )
        );
    }

    private static String encode(byte[] value){
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
}
