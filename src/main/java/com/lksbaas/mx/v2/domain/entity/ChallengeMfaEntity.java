package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Challenge temporal de autenticación (verificación de correo previa al enrolamiento TOTP o segundo factor).
 */
@Entity
@Table(name = "challenge_mfa", schema = "seguridad")
public class ChallengeMfaEntity {

    @Id
    @Column(name = "challenge_id", nullable = false, length = 64)
    private String challengeId;

    @Column(name = "prospecto_id", nullable = false)
    private Integer prospectoId;

    @Column(name = "numero_cliente", length = 50)
    private String numeroCliente;

    @Column(name = "proposito", nullable = false, length = 40)
    private String proposito;

    @Column(name = "token_correo_asociado", length = 120)
    private String tokenCorreoAsociado;

    @Column(name = "estado", nullable = false, length = 30)
    private String estado = "PENDIENTE";

    @Column(name = "intentos_fallidos", nullable = false)
    private int intentosFallidos;

    @Column(name = "max_intentos", nullable = false)
    private int maxIntentos = 3;

    @Column(name = "ip_origen", length = 64)
    private String ipOrigen;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "expira_en", nullable = false)
    private LocalDateTime expiraEn;

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    public String getChallengeId() {
        return challengeId;
    }

    public void setChallengeId(String challengeId) {
        this.challengeId = challengeId;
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

    public String getProposito() {
        return proposito;
    }

    public void setProposito(String proposito) {
        this.proposito = proposito;
    }

    public String getTokenCorreoAsociado() {
        return tokenCorreoAsociado;
    }

    public void setTokenCorreoAsociado(String tokenCorreoAsociado) {
        this.tokenCorreoAsociado = tokenCorreoAsociado;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public int getIntentosFallidos() {
        return intentosFallidos;
    }

    public void setIntentosFallidos(int intentosFallidos) {
        this.intentosFallidos = intentosFallidos;
    }

    public int getMaxIntentos() {
        return maxIntentos;
    }

    public void setMaxIntentos(int maxIntentos) {
        this.maxIntentos = maxIntentos;
    }

    public String getIpOrigen() {
        return ipOrigen;
    }

    public void setIpOrigen(String ipOrigen) {
        this.ipOrigen = ipOrigen;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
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
