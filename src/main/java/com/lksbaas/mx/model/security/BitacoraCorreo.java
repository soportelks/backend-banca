package com.lksbaas.mx.model.security;

import java.time.LocalDateTime;

/**
 * Modelo de auditoría para registrar cada intento de envío de correo electrónico
 * sin almacenar códigos de verificación en texto plano.
 */
public class BitacoraCorreo {

    private Long id;
    private String identificadorUsuario;
    private String correoDestino;
    private String remitente;
    private String tipoCorreo;
    private String asunto;
    private String estado;
    private int intentos;
    private String tokenSolicitud;
    private String detalleError;
    private boolean esEntornoPrueba;
    private LocalDateTime fechaEnvio;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getIdentificadorUsuario() {
        return identificadorUsuario;
    }

    public void setIdentificadorUsuario(String identificadorUsuario) {
        this.identificadorUsuario = identificadorUsuario;
    }

    public String getCorreoDestino() {
        return correoDestino;
    }

    public void setCorreoDestino(String correoDestino) {
        this.correoDestino = correoDestino;
    }

    public String getRemitente() {
        return remitente;
    }

    public void setRemitente(String remitente) {
        this.remitente = remitente;
    }

    public String getTipoCorreo() {
        return tipoCorreo;
    }

    public void setTipoCorreo(String tipoCorreo) {
        this.tipoCorreo = tipoCorreo;
    }

    public String getAsunto() {
        return asunto;
    }

    public void setAsunto(String asunto) {
        this.asunto = asunto;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public int getIntentos() {
        return intentos;
    }

    public void setIntentos(int intentos) {
        this.intentos = intentos;
    }

    public String getTokenSolicitud() {
        return tokenSolicitud;
    }

    public void setTokenSolicitud(String tokenSolicitud) {
        this.tokenSolicitud = tokenSolicitud;
    }

    public String getDetalleError() {
        return detalleError;
    }

    public void setDetalleError(String detalleError) {
        this.detalleError = detalleError;
    }

    public boolean isEsEntornoPrueba() {
        return esEntornoPrueba;
    }

    public void setEsEntornoPrueba(boolean esEntornoPrueba) {
        this.esEntornoPrueba = esEntornoPrueba;
    }

    public LocalDateTime getFechaEnvio() {
        return fechaEnvio;
    }

    public void setFechaEnvio(LocalDateTime fechaEnvio) {
        this.fechaEnvio = fechaEnvio;
    }
}
