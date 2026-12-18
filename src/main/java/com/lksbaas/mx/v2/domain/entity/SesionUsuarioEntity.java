package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Sesión única por dispositivo/pestaña con soporte de rotación y revocación de Refresh Token.
 */
@Entity
@Table(name = "sesion_usuario", schema = "seguridad")
public class SesionUsuarioEntity {

    @Id
    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "prospecto_id", nullable = false)
    private Integer prospectoId;

    @Column(name = "numero_cliente", length = 50)
    private String numeroCliente;

    @Column(name = "numero_telefono", nullable = false, length = 30)
    private String numeroTelefono;

    @Column(name = "jti_actual", nullable = false, length = 64)
    private String jtiActual;

    @Column(name = "refresh_token_hash", nullable = false, unique = true, length = 128)
    private String refreshTokenHash;

    @Column(name = "tab_id_hash", nullable = false, length = 128)
    private String tabIdHash;

    @Column(name = "ip_origen", length = 64)
    private String ipOrigen;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "scope", nullable = false, length = 40)
    private String scope = "FULL";

    @Column(name = "estado", nullable = false, length = 30)
    private String estado = "ACTIVA";

    @Column(name = "expira_en", nullable = false)
    private LocalDateTime expiraEn;

    @Column(name = "ultimo_uso_en", nullable = false)
    private LocalDateTime ultimoUsoEn = LocalDateTime.now();

    @Column(name = "fecha_creacion", nullable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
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

    public String getNumeroTelefono() {
        return numeroTelefono;
    }

    public void setNumeroTelefono(String numeroTelefono) {
        this.numeroTelefono = numeroTelefono;
    }

    public String getJtiActual() {
        return jtiActual;
    }

    public void setJtiActual(String jtiActual) {
        this.jtiActual = jtiActual;
    }

    public String getRefreshTokenHash() {
        return refreshTokenHash;
    }

    public void setRefreshTokenHash(String refreshTokenHash) {
        this.refreshTokenHash = refreshTokenHash;
    }

    public String getTabIdHash() {
        return tabIdHash;
    }

    public void setTabIdHash(String tabIdHash) {
        this.tabIdHash = tabIdHash;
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

    public String getScope() {
        return scope;
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public LocalDateTime getExpiraEn() {
        return expiraEn;
    }

    public void setExpiraEn(LocalDateTime expiraEn) {
        this.expiraEn = expiraEn;
    }

    public LocalDateTime getUltimoUsoEn() {
        return ultimoUsoEn;
    }

    public void setUltimoUsoEn(LocalDateTime ultimoUsoEn) {
        this.ultimoUsoEn = ultimoUsoEn;
    }

    public LocalDateTime getFechaCreacion() {
        return fechaCreacion;
    }

    public void setFechaCreacion(LocalDateTime fechaCreacion) {
        this.fechaCreacion = fechaCreacion;
    }
}
