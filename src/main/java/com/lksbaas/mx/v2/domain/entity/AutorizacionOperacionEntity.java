package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Token de autorización TOTP de un solo uso ligado al cliente, sesión, tipo de operación y hash de payload.
 */
@Entity
@Table(name = "autorizacion_operacion", schema = "seguridad")
public class AutorizacionOperacionEntity {

    @Id
    @Column(name = "token_autorizacion", nullable = false, length = 64)
    private String tokenAutorizacion;

    @Column(name = "prospecto_id", nullable = false)
    private Integer prospectoId;

    @Column(name = "numero_cliente", length = 50)
    private String numeroCliente;

    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "tipo_operacion", nullable = false, length = 50)
    private String tipoOperacion;

    @Column(name = "payload_hash", nullable = false, length = 128)
    private String payloadHash;

    @Column(name = "usada", nullable = false)
    private boolean usada;

    @Column(name = "usada_en")
    private LocalDateTime usadaEn;

    @Column(name = "expira_en", nullable = false)
    private LocalDateTime expiraEn;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    public String getTokenAutorizacion() {
        return tokenAutorizacion;
    }

    public void setTokenAutorizacion(String tokenAutorizacion) {
        this.tokenAutorizacion = tokenAutorizacion;
    }

    public Integer getProspectoId() {
        return prospectoId;
    }

    public void setProspectoId(Integer prospectoId) {
        this.prospectoId = prospectoId;
    }

    public String getNumeroCliente() {
        return numeroCliente;
    }

    public void setNumeroCliente(String numeroCliente) {
        this.numeroCliente = numeroCliente;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getTipoOperacion() {
        return tipoOperacion;
    }

    public void setTipoOperacion(String tipoOperacion) {
        this.tipoOperacion = tipoOperacion;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public void setPayloadHash(String payloadHash) {
        this.payloadHash = payloadHash;
    }

    public boolean isUsada() {
        return usada;
    }

    public void setUsada(boolean usada) {
        this.usada = usada;
    }

    public LocalDateTime getUsadaEn() {
        return usadaEn;
    }

    public void setUsadaEn(LocalDateTime usadaEn) {
        this.usadaEn = usadaEn;
    }

    public LocalDateTime getExpiraEn() {
        return expiraEn;
    }

    public void setExpiraEn(LocalDateTime expiraEn) {
        this.expiraEn = expiraEn;
    }

    public LocalDateTime getFechaCreacion() {
        return fechaCreacion;
    }

    public void setFechaCreacion(LocalDateTime fechaCreacion) {
        this.fechaCreacion = fechaCreacion;
    }
}
