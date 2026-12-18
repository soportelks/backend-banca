package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.SesionUsuarioEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SesionUsuarioJpaRepository extends JpaRepository<SesionUsuarioEntity, String> {

    Optional<SesionUsuarioEntity> findBySessionId(String sessionId);

    Optional<SesionUsuarioEntity> findByRefreshTokenHash(String refreshTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SesionUsuarioEntity s WHERE s.refreshTokenHash = :refreshTokenHash")
    Optional<SesionUsuarioEntity> findByRefreshTokenHashForUpdate(@Param("refreshTokenHash") String refreshTokenHash);

    @Modifying
    @Query("UPDATE SesionUsuarioEntity s SET s.estado = 'REVOCADA' WHERE s.prospectoId = :prospectoId AND s.estado = 'ACTIVA'")
    int revocarSesionesActivasPorProspecto(@Param("prospectoId") Integer prospectoId);

    @Modifying
    @Query("UPDATE SesionUsuarioEntity s SET s.estado = 'REEMPLAZADA' WHERE s.prospectoId = :prospectoId AND s.estado = 'ACTIVA'")
    int reemplazarSesionesActivasPorProspecto(@Param("prospectoId") Integer prospectoId);

    @Modifying
    @Query("UPDATE SesionUsuarioEntity s SET s.estado = 'REVOCADA' WHERE s.sessionId = :sessionId AND s.estado = 'ACTIVA'")
    int revocarSesionPorId(@Param("sessionId") String sessionId);
}
