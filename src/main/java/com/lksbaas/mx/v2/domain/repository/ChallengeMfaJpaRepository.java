package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.ChallengeMfaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ChallengeMfaJpaRepository extends JpaRepository<ChallengeMfaEntity, String> {

    Optional<ChallengeMfaEntity> findByChallengeId(String challengeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ChallengeMfaEntity c WHERE c.challengeId = :challengeId")
    Optional<ChallengeMfaEntity> findByChallengeIdForUpdate(@Param("challengeId") String challengeId);

    @Modifying
    @Query("UPDATE ChallengeMfaEntity c SET c.estado = 'REVOCADO' WHERE c.prospectoId = :prospectoId AND c.proposito = :proposito AND c.estado = 'PENDIENTE'")
    int revocarChallengesPendientes(@Param("prospectoId") Integer prospectoId,
                                    @Param("proposito") String proposito);
}
