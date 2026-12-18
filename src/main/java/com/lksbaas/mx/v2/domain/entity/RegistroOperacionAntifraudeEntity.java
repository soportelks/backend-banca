package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Registro de operaciones SPEI completadas para evaluación de acumulados diarios y detección de duplicados.
 */
@Entity
@Table(name = "registro_operacion_antifraude", schema = "seguridad")
public class RegistroOperacionAntifraudeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "numero_cliente", nullable = false, length = 50)
    private String numeroCliente;

    @Column(name = "tipo_flujo", nullable = false, length = 20)
    private String tipoFlujo;

    @Column(name = "cuenta_beneficiario", length = 30)
    private String cuentaBeneficiario;

    @Column(name = "monto", nullable = false, precision = 16, scale = 2)
    private BigDecimal monto;

    @Column(name = "cantidad_ordenes", nullable = false)
    private int cantidadOrdenes = 1;

    @Column(name = "huella_duplicado", length = 128)
    private String huellaDuplicado;

    @Column(name = "estado", nullable = false, length = 20)
    private String estado = "COMPLETADA";

    @Column(name = "fecha_operacion", nullable = false)
    private LocalDate fechaOperacion = LocalDate.now();

    @Column(name = "fecha_registro", nullable = false)
    private LocalDateTime fechaRegistro = LocalDateTime.now();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNumeroCliente() {
        return numeroCliente;
    }

    public void setNumeroCliente(String numeroCliente) {
        this.numeroCliente = numeroCliente;
    }

    public String getTipoFlujo() {
        return tipoFlujo;
    }

    public void setTipoFlujo(String tipoFlujo) {
        this.tipoFlujo = tipoFlujo;
    }

    public String getCuentaBeneficiario() {
        return cuentaBeneficiario;
    }

    public void setCuentaBeneficiario(String cuentaBeneficiario) {
        this.cuentaBeneficiario = cuentaBeneficiario;
    }

    public BigDecimal getMonto() {
        return monto;
    }

    public void setMonto(BigDecimal monto) {
        this.monto = monto;
    }

    public int getCantidadOrdenes() {
        return cantidadOrdenes;
    }

    public void setCantidadOrdenes(int cantidadOrdenes) {
        this.cantidadOrdenes = cantidadOrdenes;
    }

    public String getHuellaDuplicado() {
        return huellaDuplicado;
    }

    public void setHuellaDuplicado(String huellaDuplicado) {
        this.huellaDuplicado = huellaDuplicado;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public LocalDate getFechaOperacion() {
        return fechaOperacion;
    }

    public void setFechaOperacion(LocalDate fechaOperacion) {
        this.fechaOperacion = fechaOperacion;
    }

    public LocalDateTime getFechaRegistro() {
        return fechaRegistro;
    }

    public void setFechaRegistro(LocalDateTime fechaRegistro) {
        this.fechaRegistro = fechaRegistro;
    }
}
