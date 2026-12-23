package com.omcryfio.account.repository;

import com.omcryfio.account.domain.RegistrationSettings;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RegistrationSettingsRepository extends JpaRepository<RegistrationSettings, Short> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT settings FROM RegistrationSettings settings WHERE settings.id = :id")
    Optional<RegistrationSettings> findByIdForUpdate(@Param("id") short id);

    @Modifying
    @Query(value = """
                INSERT INTO registration_settings (id, mode, invite_code, updated_at, lock_version)
                VALUES (1, :mode, :inviteCode, now(), 0)
                ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int insertIfMissing(@Param("mode") String mode, @Param("inviteCode") String inviteCode);
}
