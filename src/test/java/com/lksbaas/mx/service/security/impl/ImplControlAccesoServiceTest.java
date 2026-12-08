package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IControlAccesoUsuarioDAO;
import com.lksbaas.mx.model.security.ControlAccesoUsuario;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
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

    @InjectMocks
    private ImplControlAccesoService service;

    @BeforeEach
    void setUp() {
        service.setMaxIntentosPermitidos(3);
    }

    @Test
    @DisplayName("estaBloqueado retorna true cuando el usuario tiene activo=false y false cuando activo=true")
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
    @DisplayName("Hasta 3 intentos fallidos mantiene activo=true y registra LOGIN_INTENTO_FALLIDO")
    void testRegistrarIntentoFallido_HastaTresNoBloquea() {
        ControlAccesoUsuario estado = new ControlAccesoUsuario();
        estado.setIdentificadorUsuario("5512345678");
        estado.setActivo(true);
        estado.setIntentosFallidos(3);

        when(dao.registrarIntentoFallido(eq("5512345678"), eq(3), anyString())).thenReturn(estado);

        ControlAccesoUsuario res = service.registrarIntentoFallido(
                "5512345678", "cliente@gmail.com", "Contraseña incorrecta", "10.0.0.1", "Mozilla");

        assertNotNull(res);
        assertTrue(res.isActivo());
        assertFalse(res.isBloqueado());
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"),
                eq("cliente@gmail.com"),
                eq("LOGIN_INTENTO_FALLIDO"),
                eq(false),
                eq(3),
                contains("Contraseña incorrecta"),
                eq("10.0.0.1"),
                eq("Mozilla")
        );
    }

    @Test
    @DisplayName("Al superar 3 intentos (4to fallo) bloquea la cuenta y registra LOGIN_CUENTA_BLOQUEADA")
    void testRegistrarIntentoFallido_CuartoIntentoBloquea() {
        ControlAccesoUsuario estado = new ControlAccesoUsuario();
        estado.setIdentificadorUsuario("5512345678");
        estado.setActivo(false);
        estado.setIntentosFallidos(4);

        when(dao.registrarIntentoFallido(eq("5512345678"), eq(3), anyString())).thenReturn(estado);

        ControlAccesoUsuario res = service.registrarIntentoFallido(
                "5512345678", "cliente@gmail.com", "Contraseña incorrecta", "10.0.0.1", "Mozilla");

        assertNotNull(res);
        assertFalse(res.isActivo());
        assertTrue(res.isBloqueado());
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"),
                eq("cliente@gmail.com"),
                eq("LOGIN_CUENTA_BLOQUEADA"),
                eq(false),
                eq(4),
                contains("superar 3 intentos"),
                eq("10.0.0.1"),
                eq("Mozilla")
        );
    }

    @Test
    @DisplayName("registrarLoginExitoso reinicia contador de intentos y registra LOGIN_EXITOSO")
    void testRegistrarLoginExitoso() {
        service.registrarLoginExitoso("5512345678", "cliente@gmail.com", "10.0.0.1", "Chrome");

        verify(dao).reiniciarIntentos("5512345678");
        verify(bitacoraAccesoService).registrarEvento(
                eq("5512345678"),
                eq("cliente@gmail.com"),
                eq("LOGIN_EXITOSO"),
                eq(true),
                eq(0),
                contains("2FA"),
                eq("10.0.0.1"),
                eq("Chrome")
        );
    }
}
