package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import com.lksbaas.mx.service.security.IDominioCorreoService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImplAlertaSeguridadEmailServiceTest {

    @Mock
    private JavaMailSender mailSender;
    @Mock
    private IDominioCorreoService dominioCorreoService;
    @Mock
    private IBitacoraCorreoService bitacoraCorreoService;

    private ImplAlertaSeguridadEmailService service;

    @BeforeEach
    void setUp() {
        service = new ImplAlertaSeguridadEmailService(mailSender, dominioCorreoService, bitacoraCorreoService);
        ReflectionTestUtils.setField(service, "remitente", "noreply@banca.com");
    }

    @Test
    @DisplayName("Envía alerta al 5to intento fallido y registra bitácora")
    void enviaAlertaQuintoIntento() {
        when(dominioCorreoService.esCorreoPermitido("cliente@empresa.com")).thenReturn(true);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        service.enviarAlertaIntentosFallidos("5512345678", "cliente@empresa.com", 5, 7, "10.0.0.1", "Chrome");

        verify(mailSender).send(any(MimeMessage.class));
        verify(bitacoraCorreoService).registrarResultado(
                eq("5512345678"), eq("cliente@empresa.com"), eq("noreply@banca.com"),
                eq("ALERTA_INTENTOS_FALLIDOS"), anyString(), eq(true), eq(1), isNull(), isNull(), eq(false));
    }

    @Test
    @DisplayName("Rechaza dominio no permitido y no propaga fallo SMTP al bloquear cuenta")
    void respetaDominiosYEsFailSafe() {
        when(dominioCorreoService.esCorreoPermitido("ataque@malicioso.xyz")).thenReturn(false);
        service.enviarAlertaCuentaBloqueada("5512345678", "ataque@malicioso.xyz", 7, "10.0.0.1", "Chrome");
        verify(mailSender, never()).send(any(MimeMessage.class));

        when(dominioCorreoService.esCorreoPermitido("cliente@empresa.com")).thenReturn(true);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(MimeMessage.class));

        assertDoesNotThrow(() -> service.enviarAlertaCuentaBloqueada(
                "5512345678", "cliente@empresa.com", 7, "10.0.0.1", "Chrome"));
        verify(bitacoraCorreoService).registrarResultado(
                eq("5512345678"), eq("cliente@empresa.com"), eq("noreply@banca.com"),
                eq("ALERTA_CUENTA_BLOQUEADA"), anyString(), eq(false), eq(1), isNull(), contains("SMTP down"), eq(false));
    }
}
