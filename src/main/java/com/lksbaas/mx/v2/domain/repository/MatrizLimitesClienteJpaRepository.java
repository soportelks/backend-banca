package com.lksbaas.mx.v2.domain.repository;

import com.lksbaas.mx.v2.domain.entity.MatrizLimitesClienteEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MatrizLimitesClienteJpaRepository extends JpaRepository<MatrizLimitesClienteEntity, String> {

    Optional<MatrizLimitesClienteEntity> findByNumeroClienteAndActivoTrue(String numeroCliente);
}
