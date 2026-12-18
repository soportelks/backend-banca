package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.config.SeguridadCodigoProperties;
import com.lksbaas.mx.service.security.IAlertaSeguridadEmailService;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Notificador corporativo fail-safe para alertas tempranas (5to intento fallido)
 * y notificación de bloqueo de cuenta (7mo intento fallido).
 */
@Service
public class ImplAlertaSeguridadEmailService implements IAlertaSeguridadEmailService {

    private static final Logger log = LoggerFactory.getLogger(ImplAlertaSeguridadEmailService.class);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final String TXT_DIV = "</div>";

    private final JavaMailSender mailSender;
    private final IDominioCorreoService dominioCorreoService;
    private final IBitacoraCorreoService bitacoraCorreoService;

    @Value("${spring.mail.username:noreply@banca.com}")
    private String remitente = "noreply@banca.com";

    @Autowired
    public ImplAlertaSeguridadEmailService(
            JavaMailSender mailSender,
            @Autowired(required = false) IDominioCorreoService dominioCorreoService,
            @Autowired(required = false) IBitacoraCorreoService bitacoraCorreoService) {
        this.mailSender = mailSender;
        this.dominioCorreoService = dominioCorreoService;
        this.bitacoraCorreoService = bitacoraCorreoService;
    }

    @Override
    public void enviarAlertaIntentosFallidos(String usuario,
                                             String correoElectronico,
                                             int intentosActuales,
                                             int maxIntentos,
                                             String ipOrigen,
                                             String userAgent) {
        int restantes = Math.max(0, maxIntentos - intentosActuales);
        String asunto = "Alerta de seguridad: intentos fallidos de inicio de sesión";
        String cuerpoHtml = construirHtmlAlerta(
                "Actividad sospechosa detectada",
                "Se han registrado <strong>" + intentosActuales + "</strong> intentos fallidos de inicio de sesión en tu cuenta.",
                "Si alcanzas <strong>" + maxIntentos + "</strong> intentos fallidos (restan " + restantes
                        + "), tu cuenta será bloqueada automáticamente por seguridad.",
                ipOrigen,
                userAgent,
                "#d97706"
        );
        despacharSeguro(usuario, correoElectronico, "ALERTA_INTENTOS_FALLIDOS", asunto, cuerpoHtml);
    }

    @Override
    public void enviarAlertaCuentaBloqueada(String usuario,
                                            String correoElectronico,
                                            int maxIntentos,
                                            String ipOrigen,
                                            String userAgent) {
        String asunto = "Cuenta bloqueada por seguridad — Banca Web RDAM";
        String cuerpoHtml = construirHtmlAlerta(
                "Tu cuenta fue bloqueada preventivamente",
                "Tu cuenta ha sido bloqueada tras alcanzar el límite de <strong>" + maxIntentos
                        + "</strong> intentos fallidos consecutivos de inicio de sesión.",
                "Si no reconoces esta actividad, contacta de inmediato a soporte para verificar tu identidad y reactivar el acceso.",
                ipOrigen,
                userAgent,
                "#dc2626"
        );
        despacharSeguro(usuario, correoElectronico, "ALERTA_CUENTA_BLOQUEADA", asunto, cuerpoHtml);
    }

    private void despacharSeguro(String usuario,
                                 String correoElectronico,
                                 String tipoCorreo,
                                 String asunto,
                                 String cuerpoHtml) {
        if (correoElectronico == null || correoElectronico.isBlank()) {
            log.debug("[ALERTA-SEGURIDAD] Usuario {} sin correo configurado; se omite notificación {}", usuario, tipoCorreo);
            return;
        }
        String destino = correoElectronico.trim();
        String enmascarado = SeguridadCodigoProperties.enmascararCorreo(destino);

        if (dominioCorreoService != null && !dominioCorreoService.esCorreoPermitido(destino)) {
            log.debug("[ALERTA-SEGURIDAD] Correo {} rechazado por dominio no permitido para {}", enmascarado, tipoCorreo);
            registrarBitacora(usuario, destino, tipoCorreo, asunto, false, "Dominio no permitido");
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(remitente);
            helper.setTo(destino);
            helper.setSubject(asunto);
            helper.setText(cuerpoHtml, true);

            try {
                ClassPathResource logo = new ClassPathResource("images/Logo_RDAM_blanco.png");
                if (logo.exists()) {
                    helper.addInline("logoImage", logo, "image/png");
                }
            } catch (Exception ex) {
                log.warn("No se pudo adjuntar logo inline en alerta de seguridad: {}", ex.getMessage());
            }

            mailSender.send(message);
            log.debug("[ALERTA-SEGURIDAD] Notificación {} enviada exitosamente a {}", tipoCorreo, enmascarado);
            registrarBitacora(usuario, destino, tipoCorreo, asunto, true, null);
        } catch (MessagingException | RuntimeException ex) {
            log.debug("[ALERTA-SEGURIDAD] No se pudo enviar {} a {}: {}", tipoCorreo, enmascarado, ex.getMessage());
            registrarBitacora(usuario, destino, tipoCorreo, asunto, false, ex.getMessage());
        }
    }

    private void registrarBitacora(String usuario,
                                   String correo,
                                   String tipoCorreo,
                                   String asunto,
                                   boolean exitoso,
                                   String error) {
        if (bitacoraCorreoService != null) {
            bitacoraCorreoService.registrarResultado(
                    usuario, correo, remitente, tipoCorreo, asunto, exitoso, 1, null, error, false);
        }
    }

    private String construirHtmlAlerta(String titulo,
                                       String mensajePrincipal,
                                       String recomendacion,
                                       String ipOrigen,
                                       String userAgent,
                                       String colorBadge) {
        String fecha = LocalDateTime.now().format(FORMATTER);
        String ipSegura = escapeHtml(ipOrigen != null && !ipOrigen.isBlank() ? ipOrigen : "No disponible");
        String uaSeguro = escapeHtml(userAgent != null && !userAgent.isBlank() ? userAgent : "No disponible");

        return "<div style='font-family: Arial, sans-serif; background-color: #f4f4f4; padding: 20px;'>"
                + "<div style='max-width: 600px; margin: 0 auto;'>"
                + "<div style='background-color: #2b3751; padding: 20px; border-radius: 10px 10px 0 0; text-align: center;'>"
                + "<img src='cid:logoImage' alt='RDAM' style='width: 150px; height: auto;'/>"
                + "<h1 style='color: white; margin: 10px 0 0 0; font-size: 22px;'>" + titulo + "</h1>"
                + TXT_DIV
                + "<div style='background-color: #ffffff; padding: 28px; color: #333;'>"
                + "<div style='display: inline-block; background-color: " + colorBadge
                + "; color: #fff; padding: 6px 12px; border-radius: 4px; font-weight: bold; font-size: 12px; margin-bottom: 16px;'>ALERTA DE SEGURIDAD" + TXT_DIV
                + "<p style='font-size: 16px; line-height: 1.5;'>" + mensajePrincipal + "</p>"
                + "<p style='font-size: 15px; line-height: 1.5; color: #555;'>" + recomendacion + "</p>"
                + "<div style='background-color: #f8fafc; border-left: 4px solid " + colorBadge
                + "; padding: 12px 16px; margin-top: 18px; font-size: 13px; color: #475569;'>"
                + "<p style='margin: 4px 0;'><strong>Fecha y hora:</strong> " + fecha + "</p>"
                + "<p style='margin: 4px 0;'><strong>IP origen:</strong> " + ipSegura + "</p>"
                + "<p style='margin: 4px 0;'><strong>Dispositivo:</strong> " + uaSeguro + "</p>"
                + TXT_DIV
                + TXT_DIV
                + "<div style='background-color: #2b3751; padding: 14px; border-radius: 0 0 10px 10px; text-align: center;'>"
                + "<p style='color: #cbd5e1; font-size: 12px; margin: 0;'>Monitoreo automático de seguridad — Banca Web RDAM</p>"
                + TXT_DIV
                + "</div></div>";
    }

    private String escapeHtml(String input) {
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
