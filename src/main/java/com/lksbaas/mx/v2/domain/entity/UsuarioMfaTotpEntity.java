package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Secreto TOTP cifrado (AES-256-GCM) para Google Authenticator por prospecto/cliente.
 */
@Entity
@Table(name = "usuario_mfa_totp", schema = "seguridad")
public class UsuarioMfaTotpEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "prospecto_id", nullable = false, unique = true)
    private Integer prospectoId;

    @Column(name = "numero_cliente", length = 50)
    private String numeroCliente;

    @Column(name = "secreto_cifrado", nullable = false, length = 512)
    private String secretoCifrado;

    @Column(name = "iv_gcm", nullable = false, length = 64)
    private String ivGcm;

    @Column(name = "version_llave", nullable = false, length = 20)
    private String versionLlave = "v1";

    @Column(name = "algoritmo", nullable = false, length = 20)
    private String algoritmo = "HmacSHA1";

    @Column(name = "digitos", nullable = false)
    private int digitos = 6;

    @Column(name = "periodo_segundos", nullable = false)
    private int periodoSegundos = 30;

    @Column(name = "totp_activo", nullable = false)
    private boolean totpActivo;

    @Column(name = "enrolado_en")
    private LocalDateTime enroladoEn;

    @Column(name = "ultimo_paso_usado")
    private Long ultimoPasoUsado;

    @Column(name = "intentos_fallidos", nullable = false)
    private int intentosFallidos;

    @Column(name = "bloqueado_hasta")
    private LocalDateTime bloqueadoHasta;

    @Column(name = "fecha_actualizacion", nullable = false)
    private LocalDateTime fechaActualizacion = LocalDateTime.now();

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public String getSecretoCifrado() {
        return secretoCifrado;
    }

    public void setSecretoCifrado(String secretoCifrado) {
        this.secretoCifrado = secretoCifrado;
    }

    public String getIvGcm() {
        return ivGcm;
    }

    public void setIvGcm(String ivGcm) {
        this.ivGcm = ivGcm;
    }

    public String getVersionLlave() {
        return versionLlave;
    }

    public void setVersionLlave(String versionLlave) {
        this.versionLlave = versionLlave;
    }

    public String getAlgoritmo() {
        return algoritmo;
    }

    public void setAlgoritmo(String algoritmo) {
        this.algoritmo = algoritmo;
    }

    public int getDigitos() {
        return digitos;
    }

    public void setDigitos(int digitos) {
        this.digitos = digitos;
    }

    public int getPeriodoSegundos() {
        return periodoSegundos;
    }

    public void setPeriodoSegundos(int periodoSegundos) {
        this.periodoSegundos = periodoSegundos;
    }

    public boolean isTotpActivo() {
        return totpActivo;
    }

    public void setTotpActivo(boolean totpActivo) {
        this.totpActivo = totpActivo;
    }

    public LocalDateTime getEnroladoEn() {
        return enroladoEn;
    }

    public void setEnroladoEn(LocalDateTime enroladoEn) {
        this.enroladoEn = enroladoEn;
    }

    public Long getUltimoPasoUsado() {
        return ultimoPasoUsado;
    }

    public void setUltimoPasoUsado(Long ultimoPasoUsado) {
        this.ultimoPasoUsado = ultimoPasoUsado;
    }

    public int getIntentosFallidos() {
        return intentosFallidos;
    }

    public void setIntentosFallidos(int intentosFallidos) {
        this.intentosFallidos = intentosFallidos;
    }

    public LocalDateTime getBloqueadoHasta() {
        return bloqueadoHasta;
    }

    public void setBloqueadoHasta(LocalDateTime bloqueadoHasta) {
        this.bloqueadoHasta = bloqueadoHasta;
    }

    public LocalDateTime getFechaActualizacion() {
        return fechaActualizacion;
    }

    public void setFechaActualizacion(LocalDateTime fechaActualizacion) {
        this.fechaActualizacion = fechaActualizacion;
    }
}
