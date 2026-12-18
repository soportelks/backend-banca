package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.ProspectoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProspectoJpaRepository extends JpaRepository<ProspectoEntity, Integer> {

    @Query(value = """
            SELECT pp.*
            FROM onboarding.prospecto pp
            INNER JOIN clientes.clientes_prospectos cp ON cp.prospecto_id = pp.prospecto_id
            WHERE pp.numero_telefono = :numeroTelefono
              AND cp.tipo_sistema_id = 2
            ORDER BY pp.prospecto_id DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<ProspectoEntity> findByNumeroTelefono(@Param("numeroTelefono") String numeroTelefono);

    @Query(value = """
            SELECT cli.numero_cliente
            FROM clientes.clientes_prospectos cp
            INNER JOIN clientes.clientes cli ON cp.cliente_id = cli.cliente_id
            WHERE cp.prospecto_id = :prospectoId
              AND cp.tipo_sistema_id = 2
            LIMIT 1
            """, nativeQuery = true)
    Optional<String> findNumeroClienteByProspectoId(@Param("prospectoId") Integer prospectoId);

    @Query(value = """
            SELECT cl.clabe
            FROM clientes.clientes_prospectos cp
            INNER JOIN clientes.clabes_clientes cl ON cp.cliente_id = cl.cliente_id
            WHERE cp.prospecto_id = :prospectoId
              AND cp.tipo_sistema_id = 2
            LIMIT 1
            """, nativeQuery = true)
    Optional<String> findClabeByProspectoId(@Param("prospectoId") Integer prospectoId);
}
