package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.AutorizacionOperacionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface AutorizacionOperacionJpaRepository extends JpaRepository<AutorizacionOperacionEntity, String> {

    Optional<AutorizacionOperacionEntity> findByTokenAutorizacion(String tokenAutorizacion);

    @Modifying
    @Query("""
            UPDATE AutorizacionOperacionEntity a
               SET a.usada = true,
                   a.usadaEn = :ahora
             WHERE a.tokenAutorizacion = :tokenAutorizacion
               AND a.prospectoId = :prospectoId
               AND (:numeroCliente IS NULL OR a.numeroCliente = :numeroCliente)
               AND a.sessionId = :sessionId
               AND a.tipoOperacion = :tipoOperacion
               AND a.payloadHash = :payloadHash
               AND a.usada = false
               AND a.expiraEn > :ahora
            """)
    int consumirAtomicamente(@Param("tokenAutorizacion") String tokenAutorizacion,
                             @Param("prospectoId") Integer prospectoId,
                             @Param("numeroCliente") String numeroCliente,
                             @Param("sessionId") String sessionId,
                             @Param("tipoOperacion") String tipoOperacion,
                             @Param("payloadHash") String payloadHash,
                             @Param("ahora") LocalDateTime ahora);

    @Modifying
    @Query("""
            UPDATE AutorizacionOperacionEntity a
               SET a.usada = true,
                   a.usadaEn = :ahora
             WHERE a.tokenAutorizacion = :tokenAutorizacion
               AND a.prospectoId = :prospectoId
               AND (:numeroCliente IS NULL OR a.numeroCliente = :numeroCliente)
               AND a.sessionId = :sessionId
               AND a.tipoOperacion = :tipoOperacion
               AND a.usada = false
               AND a.expiraEn > :ahora
            """)
    int consumirAtomicamentePorSesion(@Param("tokenAutorizacion") String tokenAutorizacion,
                                      @Param("prospectoId") Integer prospectoId,
                                      @Param("numeroCliente") String numeroCliente,
                                      @Param("sessionId") String sessionId,
                                      @Param("tipoOperacion") String tipoOperacion,
                                      @Param("ahora") LocalDateTime ahora);

    @Query("""
            SELECT (COUNT(a) > 0)
              FROM AutorizacionOperacionEntity a
             WHERE a.tokenAutorizacion = :tokenAutorizacion
               AND a.prospectoId = :prospectoId
               AND (:numeroCliente IS NULL OR a.numeroCliente = :numeroCliente)
               AND a.sessionId = :sessionId
               AND a.tipoOperacion = :tipoOperacion
               AND a.payloadHash = :payloadHash
               AND a.usada = false
               AND a.expiraEn > :ahora
            """)
    boolean existeAutorizacionVigente(@Param("tokenAutorizacion") String tokenAutorizacion,
                                      @Param("prospectoId") Integer prospectoId,
                                      @Param("numeroCliente") String numeroCliente,
                                      @Param("sessionId") String sessionId,
                                      @Param("tipoOperacion") String tipoOperacion,
                                      @Param("payloadHash") String payloadHash,
                                      @Param("ahora") LocalDateTime ahora);

    @Query("""
            SELECT (COUNT(a) > 0)
              FROM AutorizacionOperacionEntity a
             WHERE a.tokenAutorizacion = :tokenAutorizacion
               AND a.prospectoId = :prospectoId
               AND (:numeroCliente IS NULL OR a.numeroCliente = :numeroCliente)
               AND a.sessionId = :sessionId
               AND a.tipoOperacion = :tipoOperacion
               AND a.usada = false
               AND a.expiraEn > :ahora
            """)
    boolean existeAutorizacionVigentePorSesion(@Param("tokenAutorizacion") String tokenAutorizacion,
                                               @Param("prospectoId") Integer prospectoId,
                                               @Param("numeroCliente") String numeroCliente,
                                               @Param("sessionId") String sessionId,
                                               @Param("tipoOperacion") String tipoOperacion,
                                               @Param("ahora") LocalDateTime ahora);
}
