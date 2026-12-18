package com.lksbaas.mx.v2.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;

import java.time.LocalDateTime;

/**
 * Entidad JPA para la tabla existente onboarding.prospecto.
 * Mapea los campos de identidad, sesión heredada y migración de contraseña a BCrypt.
 */
@Entity
@DynamicUpdate
@Table(name = "prospecto", schema = "onboarding")
public class ProspectoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "prospecto_id")
    private Integer prospectoId;

    @Column(name = "cve_prospecto", insertable = false, updatable = false)
    private String claveProspecto;

    @Column(name = "nombre_prospecto", updatable = false)
    private String nombreProspecto;

    @Column(name = "apellido_paterno_prospecto", updatable = false)
    private String apellidoPaterno;

    @Column(name = "apellido_materno_prospecto", updatable = false)
    private String apellidoMaterno;

    @Column(name = "correo_electronico", updatable = false)
    private String correoElectronico;

    @Column(name = "numero_telefono", updatable = false)
    private String numeroTelefono;

    @Column(name = "contrasena", updatable = false)
    private String contrasenaLegacy;

    @Column(name = "contrasena_hash")
    private String contrasenaHash;

    @Column(name = "contrasena_algoritmo")
    private String contrasenaAlgoritmo;

    @Column(name = "requiere_cambio_contrasena")
    private Boolean requiereCambioContrasena;

    @Column(name = "fecha_cambio_contrasena")
    private LocalDateTime fechaCambioContrasena;

    public Integer getProspectoId() {
        return prospectoId;
    }

    public void setProspectoId(Integer prospectoId) {
        this.prospectoId = prospectoId;
    }

    public String getClaveProspecto() {
        return claveProspecto;
    }

    public void setClaveProspecto(String claveProspecto) {
        this.claveProspecto = claveProspecto;
    }

    public String getNombreProspecto() {
        return nombreProspecto;
    }

    public void setNombreProspecto(String nombreProspecto) {
        this.nombreProspecto = nombreProspecto;
    }

    public String getApellidoPaterno() {
        return apellidoPaterno;
    }

    public void setApellidoPaterno(String apellidoPaterno) {
        this.apellidoPaterno = apellidoPaterno;
    }

    public String getApellidoMaterno() {
        return apellidoMaterno;
    }

    public void setApellidoMaterno(String apellidoMaterno) {
        this.apellidoMaterno = apellidoMaterno;
    }

    public String getNombreCompleto() {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, nombreProspecto);
        appendPart(sb, apellidoPaterno);
        appendPart(sb, apellidoMaterno);
        return sb.toString();
    }

    private void appendPart(StringBuilder sb, String part) {
        if (part != null && !part.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(part.trim());
        }
    }

    public String getCorreoElectronico() {
        return correoElectronico;
    }

    public void setCorreoElectronico(String correoElectronico) {
        this.correoElectronico = correoElectronico;
    }

    public String getNumeroTelefono() {
        return numeroTelefono;
    }

    public void setNumeroTelefono(String numeroTelefono) {
        this.numeroTelefono = numeroTelefono;
    }

    public String getContrasenaLegacy() {
        return contrasenaLegacy;
    }

    public void setContrasenaLegacy(String contrasenaLegacy) {
        this.contrasenaLegacy = contrasenaLegacy;
    }

    public String getContrasenaHash() {
        return contrasenaHash;
    }

    public void setContrasenaHash(String contrasenaHash) {
        this.contrasenaHash = contrasenaHash;
    }

    public String getContrasenaAlgoritmo() {
        return contrasenaAlgoritmo;
    }

    public void setContrasenaAlgoritmo(String contrasenaAlgoritmo) {
        this.contrasenaAlgoritmo = contrasenaAlgoritmo;
    }

    public Boolean getRequiereCambioContrasena() {
        return requiereCambioContrasena;
    }

    public void setRequiereCambioContrasena(Boolean requiereCambioContrasena) {
        this.requiereCambioContrasena = requiereCambioContrasena;
    }

    public LocalDateTime getFechaCambioContrasena() {
        return fechaCambioContrasena;
    }

    public void setFechaCambioContrasena(LocalDateTime fechaCambioContrasena) {
        this.fechaCambioContrasena = fechaCambioContrasena;
    }
}
