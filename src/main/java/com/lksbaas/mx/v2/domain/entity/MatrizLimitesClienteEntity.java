package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Matriz de límites transaccionales antifraude configurables por cliente (o 'DEFAULT' global).
 */
@Entity
@Table(name = "matriz_limites_cliente", schema = "seguridad")
public class MatrizLimitesClienteEntity {

    @Id
    @Column(name = "numero_cliente", length = 50, nullable = false)
    private String numeroCliente;

    @Column(name = "monto_max_operacion_individual", nullable = false, precision = 16, scale = 2)
    private BigDecimal montoMaxOperacionIndividual = new BigDecimal("500000.00");

    @Column(name = "monto_max_diario_individual", nullable = false, precision = 16, scale = 2)
    private BigDecimal montoMaxDiarioIndividual = new BigDecimal("2000000.00");

    @Column(name = "max_operaciones_dia_individual", nullable = false)
    private int maxOperacionesDiaIndividual = 50;

    @Column(name = "ventana_duplicado_minutos", nullable = false)
    private int ventanaDuplicadoMinutos = 5;

    @Column(name = "monto_max_lote_masivo", nullable = false, precision = 16, scale = 2)
    private BigDecimal montoMaxLoteMasivo = new BigDecimal("5000000.00");

    @Column(name = "monto_max_diario_masivo", nullable = false, precision = 16, scale = 2)
    private BigDecimal montoMaxDiarioMasivo = new BigDecimal("15000000.00");

    @Column(name = "max_lotes_dia_masivo", nullable = false)
    private int maxLotesDiaMasivo = 5;

    @Column(name = "max_ordenes_por_lote_masivo", nullable = false)
    private int maxOrdenesPorLoteMasivo = 250;

    @Column(name = "bloquear_duplicados_en_lote", nullable = false)
    private boolean bloquearDuplicadosEnLote = true;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    @Column(name = "fecha_actualizacion", nullable = false)
    private LocalDateTime fechaActualizacion = LocalDateTime.now();

    public String getNumeroCliente() {
        return numeroCliente;
    }

    public void setNumeroCliente(String numeroCliente) {
        this.numeroCliente = numeroCliente;
    }

    public BigDecimal getMontoMaxOperacionIndividual() {
        return montoMaxOperacionIndividual;
    }

    public void setMontoMaxOperacionIndividual(BigDecimal montoMaxOperacionIndividual) {
        this.montoMaxOperacionIndividual = montoMaxOperacionIndividual;
    }

    public BigDecimal getMontoMaxDiarioIndividual() {
        return montoMaxDiarioIndividual;
    }

    public void setMontoMaxDiarioIndividual(BigDecimal montoMaxDiarioIndividual) {
        this.montoMaxDiarioIndividual = montoMaxDiarioIndividual;
    }

    public int getMaxOperacionesDiaIndividual() {
        return maxOperacionesDiaIndividual;
    }

    public void setMaxOperacionesDiaIndividual(int maxOperacionesDiaIndividual) {
        this.maxOperacionesDiaIndividual = maxOperacionesDiaIndividual;
    }

    public int getVentanaDuplicadoMinutos() {
        return ventanaDuplicadoMinutos;
    }

    public void setVentanaDuplicadoMinutos(int ventanaDuplicadoMinutos) {
        this.ventanaDuplicadoMinutos = ventanaDuplicadoMinutos;
    }

    public BigDecimal getMontoMaxLoteMasivo() {
        return montoMaxLoteMasivo;
    }

    public void setMontoMaxLoteMasivo(BigDecimal montoMaxLoteMasivo) {
        this.montoMaxLoteMasivo = montoMaxLoteMasivo;
    }

    public BigDecimal getMontoMaxDiarioMasivo() {
        return montoMaxDiarioMasivo;
    }

    public void setMontoMaxDiarioMasivo(BigDecimal montoMaxDiarioMasivo) {
        this.montoMaxDiarioMasivo = montoMaxDiarioMasivo;
    }

    public int getMaxLotesDiaMasivo() {
        return maxLotesDiaMasivo;
    }

    public void setMaxLotesDiaMasivo(int maxLotesDiaMasivo) {
        this.maxLotesDiaMasivo = maxLotesDiaMasivo;
    }

    public int getMaxOrdenesPorLoteMasivo() {
        return maxOrdenesPorLoteMasivo;
    }

    public void setMaxOrdenesPorLoteMasivo(int maxOrdenesPorLoteMasivo) {
        this.maxOrdenesPorLoteMasivo = maxOrdenesPorLoteMasivo;
    }

    public boolean isBloquearDuplicadosEnLote() {
        return bloquearDuplicadosEnLote;
    }

    public void setBloquearDuplicadosEnLote(boolean bloquearDuplicadosEnLote) {
        this.bloquearDuplicadosEnLote = bloquearDuplicadosEnLote;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    public LocalDateTime getFechaActualizacion() {
        return fechaActualizacion;
    }

    public void setFechaActualizacion(LocalDateTime fechaActualizacion) {
        this.fechaActualizacion = fechaActualizacion;
    }
}
