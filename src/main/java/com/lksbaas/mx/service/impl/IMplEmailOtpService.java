package com.lksbaas.mx.service.impl;

import com.lksbaas.mx.exception.ErrorOperacionException;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import javax.mail.MessagingException;
import javax.mail.internet.MimeMessage;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.security.SecureRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

@Service
public class IMplEmailOtpService {
    private static final String TXT_DIV = "</div>";


    private static final Logger LOGGER = Logger.getLogger(IMplEmailOtpService.class.getName());

    @Value("${email.logo.url}")
    private String logoUrl;

    @Value("${spring.mail.username}")
    private String sender;

    private final JavaMailSender mailSender;

    private final IBitacoraCorreoService bitacoraCorreoService;

    private final IDominioCorreoService dominioCorreoService;

    public IMplEmailOtpService(JavaMailSender mailSender,
                               IBitacoraCorreoService bitacoraCorreoService,
                               IDominioCorreoService dominioCorreoService) {
        this.mailSender = mailSender;
        this.bitacoraCorreoService = bitacoraCorreoService;
        this.dominioCorreoService = dominioCorreoService;
    }

    private final Map<String, OtpData> otpStorage = new ConcurrentHashMap<>();
    private final SecureRandom secureRandom = new SecureRandom();
    private static final int OTP_EXPIRATION_MINUTES = 2;

    public void sendOtp(String email) {
        String correo = normalizeEmail(email);
        String usuario = resolverUsuarioContexto();
        if (dominioCorreoService != null) {
            dominioCorreoService.validarCorreoPermitido(correo, usuario, "OTP_LEGACY");
        }
        int otp = generateOtp();
        otpStorage.put(correo, new OtpData(otp, LocalDateTime.now()));
        try {
            sendEmailWithRetry(correo, otp, 1);
            if (bitacoraCorreoService != null) {
                bitacoraCorreoService.registrarResultado(
                        usuario, correo, sender, "OTP_LEGACY", "Código de Verificación",
                        true, 1, null, null, false);
            }
        } catch (RuntimeException e) {
            if (bitacoraCorreoService != null) {
                bitacoraCorreoService.registrarResultado(
                        usuario, correo, sender, "OTP_LEGACY", "Código de Verificación",
                        false, 2, null, e.getMessage(), false);
            }
            throw e;
        }
    }

    private String resolverUsuarioContexto() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return null;
    }

    private void sendEmailWithRetry(String email, int otp, int maxRetries) {
        int attempt = 0;
        Exception lastError = null;
        while (attempt <= maxRetries) {
            try {
                doSendEmail(email, otp);
                return; // éxito
            } catch (Exception e) {
                attempt++;
                lastError = e;
                LOGGER.log(java.util.logging.Level.WARNING, "Intento {0} fallido al enviar OTP: {1}", new Object[] { attempt, e.getMessage() });
                if (attempt <= maxRetries) {
                    try { Thread.sleep(800L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                }
            }
        }
        LOGGER.log(java.util.logging.Level.SEVERE, "No se pudo enviar el correo OTP después de {0} intentos.", maxRetries);
        if (lastError instanceof RuntimeException runtimeException) throw runtimeException;
        throw new ErrorOperacionException("Fallo al enviar correo OTP", lastError);
    }

    private void doSendEmail(String email, int otp) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true);

        helper.setFrom(sender);
        helper.setTo(email);
        helper.setSubject("Código de Verificación");

        String horaActual = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));

        // Usa el mismo content ID que usarás en el HTML
        String contentId = "logoImage";

        String htmlMsg = "<div style='font-family: Arial, sans-serif; background-color: #f4f4f4; padding: 20px;'>"
                + "<div style='max-width: 600px; margin: 0 auto;'>"

                // Encabezado azul con imagen
                + "<div style='background-color: #2b3751; padding: 20px; border-radius: 10px 10px 0 0; text-align: center;'>"
                + "<img src='cid:" + contentId + "' alt='Logo' style='width: 150px; height: auto;'/>"
                + "<h1 style='color: white; margin: 10px 0 0 0; font-size: 24px;'>Bienvenido a la Banca Web</h1>"
                + TXT_DIV

                // Contenido principal
                + "<div style='background-color: #ffffff; padding: 30px; text-align: center;'>"
                + "<h2 style='color: #333; font-size: 26px;'>¡Hola!</h2>"
                + "<p style='font-size: 18px; color: #555;'>Tu código de verificación es:</p>"
                + "<div style='font-size: 36px; font-weight: bold; color: #007BFF; margin: 20px 0;'>" + otp
                + TXT_DIV
                + "<p style='font-size: 16px; color: #777;'>Este código expirará en <strong>2 minutos</strong>.</p>"
                + TXT_DIV

                // Pie azul
                + "<div style='background-color: #2b3751; padding: 15px; border-radius: 0 0 10px 10px; text-align: center;'>"
                + "<p style='color: white; font-size: 14px; margin: 0;'>Hora de envío: " + horaActual + "</p>"
                + TXT_DIV

                + "</div></div>";

        helper.setText(htmlMsg, true);

        ClassPathResource resource = new ClassPathResource("images/Logo_RDAM_blanco.png");
        helper.addInline(contentId, resource, "image/png");

        mailSender.send(message);
    }

    public boolean verifyOtp(String email, int enteredOtp) {
        String correo = normalizeEmail(email);
        OtpData otpData = otpStorage.get(correo);
        if (otpData == null) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now();

        if (otpData.getTimestamp().plusMinutes(OTP_EXPIRATION_MINUTES).isBefore(now)) {
            otpStorage.remove(correo);
            return false;
        }

        boolean isValid = otpData.getOtp() == enteredOtp;
        if (isValid) {
            otpStorage.remove(correo);
        }
        return isValid;
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private int generateOtp() {
        return secureRandom.nextInt(900000) + 100000;
    }

    private static class OtpData {
        private final int otp;
        private final LocalDateTime timestamp;

        public OtpData(int otp, LocalDateTime timestamp) {
            this.otp = otp;
            this.timestamp = timestamp;
        }

        public int getOtp() {
            return otp;
        }

        public LocalDateTime getTimestamp() {
            return timestamp;
        }
    }
}
