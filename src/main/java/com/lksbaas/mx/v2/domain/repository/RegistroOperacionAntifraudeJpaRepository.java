package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.RegistroOperacionAntifraudeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public interface RegistroOperacionAntifraudeJpaRepository extends JpaRepository<RegistroOperacionAntifraudeEntity, Long> {

    @Query("""
        SELECT COALESCE(SUM(r.monto), 0)
        FROM RegistroOperacionAntifraudeEntity r
        WHERE r.numeroCliente = :numeroCliente
          AND r.tipoFlujo = :tipoFlujo
          AND r.fechaOperacion = :fechaOperacion
          AND r.estado = 'COMPLETADA'
    """)
    BigDecimal sumMontoDiario(
            @Param("numeroCliente") String numeroCliente,
            @Param("tipoFlujo") String tipoFlujo,
            @Param("fechaOperacion") LocalDate fechaOperacion
    );

    @Query("""
        SELECT COUNT(r)
        FROM RegistroOperacionAntifraudeEntity r
        WHERE r.numeroCliente = :numeroCliente
          AND r.tipoFlujo = :tipoFlujo
          AND r.fechaOperacion = :fechaOperacion
          AND r.estado = 'COMPLETADA'
    """)
    long countOperacionesDiarias(
            @Param("numeroCliente") String numeroCliente,
            @Param("tipoFlujo") String tipoFlujo,
            @Param("fechaOperacion") LocalDate fechaOperacion
    );

    @Query("""
        SELECT (COUNT(r) > 0)
        FROM RegistroOperacionAntifraudeEntity r
        WHERE r.numeroCliente = :numeroCliente
          AND r.tipoFlujo = :tipoFlujo
          AND r.huellaDuplicado = :huella
          AND r.fechaRegistro >= :desde
          AND r.estado = 'COMPLETADA'
    """)
    boolean existsDuplicadoReciente(
            @Param("numeroCliente") String numeroCliente,
            @Param("tipoFlujo") String tipoFlujo,
            @Param("huella") String huella,
            @Param("desde") LocalDateTime desde
    );
}
