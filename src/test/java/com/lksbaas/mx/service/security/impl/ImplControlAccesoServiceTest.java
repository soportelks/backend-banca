package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IControlAccesoUsuarioDAO;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.service.security.IAlertaSeguridadEmailService;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImplControlAccesoServiceTest {

    @Mock
    private IControlAccesoUsuarioDAO dao;

    @Mock
    private IBitacoraAccesoService bitacoraAccesoService;

    @Mock
    private IAlertaSeguridadEmailService alertaSeguridadEmailService;

    private ImplControlAccesoService service;

    @BeforeEach
    void setUp() {
        service = new ImplControlAccesoService(dao, bitacoraAccesoService, alertaSeguridadEmailService);
        service.setMaxIntentosPermitidos(7);
        service.setUmbralAlertaIntentos(5);
    }

    @Test
    @DisplayName("estaBloqueado retorna true cuando activo=false y false cuando activo=true o sin registro")
    void testEstaBloqueado() {
        ControlAccesoUsuario activa = new ControlAccesoUsuario();
        activa.setActivo(true);
        when(dao.obtenerPorUsuario("5511111111")).thenReturn(Optional.of(activa));
        assertFalse(service.estaBloqueado("5511111111"));

        ControlAccesoUsuario bloqueada = new ControlAccesoUsuario();
        bloqueada.setActivo(false);
        when(dao.obtenerPorUsuario("5522222222")).thenReturn(Optional.of(bloqueada));
        assertTrue(service.estaBloqueado("5522222222"));

        when(dao.obtenerPorUsuario("5533333333")).thenReturn(Optional.empty());
        assertFalse(service.estaBloqueado("5533333333"));
    }

    @Test
    @DisplayName("Intentos 1 a 4 y 6 registran fallo sin disparar alerta ni bloqueo")
    void testIntentosSinAlertaNiBloqueo() {
        ControlAccesoUsuario intento4 = crearEstado(true, 4);
        when(dao.registrarIntentoFallido(eq("5512345678"), eq(7), anyString())).thenReturn(intento4);

        ControlAccesoUsuario res4 = service.registrarIntentoFallido(
                "5512345678", "cliente@gmail.com", "Contraseña incorrecta", "10.0.0.1", "Mozilla");

        assertNotNull(res4);
        assertTrue(res4.isActivo());
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"), eq("cliente@gmail.com"), eq("LOGIN_INTENTO_FALLIDO"),
                eq(false), eq(4), contains("Contraseña incorrecta"), eq("10.0.0.1"), eq("Mozilla"));
        verifyNoInteractions(alertaSeguridadEmailService);

        ControlAccesoUsuario intento6 = crearEstado(true, 6);
        when(dao.registrarIntentoFallido(eq("5512345678"), eq(7), anyString())).thenReturn(intento6);
        service.registrarIntentoFallido(
                "5512345678", "cliente@gmail.com", "Contraseña incorrecta", "10.0.0.1", "Mozilla");
        verifyNoInteractions(alertaSeguridadEmailService);
    }

    @Test
    @DisplayName("Al 5to intento fallido envía correo de alerta preventiva sin bloquear aún")
    void testQuintoIntentoEnviaAlerta() {
        ControlAccesoUsuario intento5 = crearEstado(true, 5);
        when(dao.registrarIntentoFallido(eq("5512345678"), eq(7), anyString())).thenReturn(intento5);

        ControlAccesoUsuario res = service.registrarIntentoFallido(
                "5512345678", "cliente@gmail.com", "Contraseña incorrecta", "10.0.0.1", "Mozilla");

        assertNotNull(res);
        assertTrue(res.isActivo());
        assertFalse(res.isBloqueado());
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"), eq("cliente@gmail.com"), eq("LOGIN_ALERTA_INTENTOS"),
                eq(false), eq(5), contains("5 de 7 intentos"), eq("10.0.0.1"), eq("Mozilla"));
        verify(alertaSeguridadEmailService).enviarAlertaIntentosFallidos(
                "5512345678", "cliente@gmail.com", 5, 7, "10.0.0.1", "Mozilla");
        verify(alertaSeguridadEmailService, never()).enviarAlertaCuentaBloqueada(any(), any(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("Al 7mo intento fallido bloquea la cuenta y envía notificación de bloqueo")
    void testSeptimoIntentoBloqueaYNotifica() {
        ControlAccesoUsuario intento7 = crearEstado(false, 7);
        when(dao.registrarIntentoFallido(eq("5512345678"), eq(7), anyString())).thenReturn(intento7);

        ControlAccesoUsuario res = service.registrarIntentoFallido(
                "5512345678", "cliente@gmail.com", "Contraseña incorrecta", "10.0.0.1", "Mozilla");

        assertNotNull(res);
        assertFalse(res.isActivo());
        assertTrue(res.isBloqueado());
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"), eq("cliente@gmail.com"), eq("LOGIN_CUENTA_BLOQUEADA"),
                eq(false), eq(7), contains("alcanzar 7 intentos"), eq("10.0.0.1"), eq("Mozilla"));
        verify(alertaSeguridadEmailService).enviarAlertaCuentaBloqueada(
                "5512345678", "cliente@gmail.com", 7, "10.0.0.1", "Mozilla");
    }

    @Test
    @DisplayName("registrarLoginExitoso reinicia contador de intentos y registra LOGIN_EXITOSO")
    void testRegistrarLoginExitoso() {
        service.registrarLoginExitoso("5512345678", "cliente@gmail.com", "10.0.0.1", "Chrome");

        verify(dao).reiniciarIntentos("5512345678");
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"), eq("cliente@gmail.com"), eq("LOGIN_EXITOSO"),
                eq(true), eq(0), anyString(), eq("10.0.0.1"), eq("Chrome"));
    }

    private ControlAccesoUsuario crearEstado(boolean activo, int intentos) {
        ControlAccesoUsuario estado = new ControlAccesoUsuario();
        estado.setIdentificadorUsuario("5512345678");
        estado.setActivo(activo);
        estado.setIntentosFallidos(intentos);
        return estado;
    }
}
