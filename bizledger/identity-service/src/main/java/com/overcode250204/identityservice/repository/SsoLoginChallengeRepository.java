package com.overcode250204.identityservice.repository;

import com.overcode250204.identityservice.entity.SsoLoginChallenge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.UUID;

public interface SsoLoginChallengeRepository extends JpaRepository<SsoLoginChallenge, UUID> {
    @Modifying
    @Query("""
            update SsoLoginChallenge challenge
               set challenge.consumedAt = :now
             where challenge.provider = :provider
               and challenge.stateHash = :stateHash
               and challenge.nonceHash = :nonceHash
               and challenge.expiresAt > :now
               and challenge.consumedAt is null
            """)
    int consumeChallenge(
            @Param("provider") String provider,
            @Param("stateHash") String stateHash,
            @Param("nonceHash") String nonceHash,
            @Param("now") OffsetDateTime now);
}
