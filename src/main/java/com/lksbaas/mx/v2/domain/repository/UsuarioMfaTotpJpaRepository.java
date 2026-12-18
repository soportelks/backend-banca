package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.UsuarioMfaTotpEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UsuarioMfaTotpJpaRepository extends JpaRepository<UsuarioMfaTotpEntity, Long> {

    Optional<UsuarioMfaTotpEntity> findByProspectoId(Integer prospectoId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UsuarioMfaTotpEntity u WHERE u.prospectoId = :prospectoId")
    Optional<UsuarioMfaTotpEntity> findByProspectoIdForUpdate(@Param("prospectoId") Integer prospectoId);
}
