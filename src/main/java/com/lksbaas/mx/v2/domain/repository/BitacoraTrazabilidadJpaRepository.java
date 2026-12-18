package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.BitacoraTrazabilidadEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BitacoraTrazabilidadJpaRepository extends JpaRepository<BitacoraTrazabilidadEntity, Long> {

    List<BitacoraTrazabilidadEntity> findTop50ByIdentificadorUsuarioOrderByFechaEventoDesc(String identificadorUsuario);

    List<BitacoraTrazabilidadEntity> findTop50ByCategoriaOrderByFechaEventoDesc(String categoria);
}
