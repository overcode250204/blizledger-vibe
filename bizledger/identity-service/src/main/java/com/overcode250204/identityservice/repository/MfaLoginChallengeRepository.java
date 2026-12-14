package com.overcode250204.identityservice.repository;

import com.overcode250204.identityservice.entity.MfaLoginChallenge;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface MfaLoginChallengeRepository extends JpaRepository<MfaLoginChallenge, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select challenge from MfaLoginChallenge challenge where challenge.challengeHash = :hash")
    Optional<MfaLoginChallenge> findByHashForUpdate(@Param("hash") String hash);

    @Modifying
    @Query("delete from MfaLoginChallenge challenge where challenge.expiresAt < :now")
    int deleteExpiredBefore(@Param("now") OffsetDateTime now);
}
