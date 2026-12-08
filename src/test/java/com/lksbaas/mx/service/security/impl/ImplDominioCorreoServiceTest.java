package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IDominioCorreoDAO;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.security.BitacoraCorreo;
import com.lksbaas.mx.service.security.IBitacoraAccesoService;
import com.lksbaas.mx.service.security.IBitacoraCorreoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImplDominioCorreoServiceTest {

    @Mock
    private IDominioCorreoDAO dao;

    @Mock
    private IBitacoraCorreoService bitacoraCorreoService;

    @Mock
    private IBitacoraAccesoService bitacoraAccesoService;

    @InjectMocks
    private ImplDominioCorreoService service;

    @Test
    @DisplayName("Dominio autorizado en minúsculas o mayúsculas es permitido sin lanzar excepción")
    void testValidarCorreoPermitido_Exito() {
        when(dao.estaDominioPermitido("gpoaguila.com")).thenReturn(true);

        assertDoesNotThrow(() ->
                service.validarCorreoPermitido("  Stephanie.Montiel@GpoAguila.COM ", "5512345678", "INICIO_SESION"));

        verify(bitacoraCorreoService, never()).registrarEnvio(any());
        verify(bitacoraAccesoService, never()).registrarEvento(any(), any(), any(), anyBoolean(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Dominio fraudulento (fldubai.com) es bloqueado, bitacorizado y lanza CodigoSeguridadException")
    void testValidarCorreoPermitido_BloqueadoYBitacorizado() {
        when(dao.estaDominioPermitido("fldubai.com")).thenReturn(false);

        assertThrows(CodigoSeguridadException.class, () ->
                service.validarCorreoPermitido("ataque@fldubai.com", "5599000322", "INICIO_SESION"));

        ArgumentCaptor<BitacoraCorreo> correoCaptor = ArgumentCaptor.forClass(BitacoraCorreo.class);
        verify(bitacoraCorreoService).registrarEnvio(correoCaptor.capture());
        assertEquals("BLOQUEADO_DOMINIO", correoCaptor.getValue().getEstado());
        assertEquals("INICIO_SESION", correoCaptor.getValue().getTipoCorreo());
        assertEquals("ataque@fldubai.com", correoCaptor.getValue().getCorreoDestino());

        verify(bitacoraAccesoService).registrarEvento(
                eq("5599000322"),
                eq("ataque@fldubai.com"),
                eq("DOMINIO_CORREO_RECHAZADO"),
                eq(false),
                isNull(),
                contains("fldubai.com"),
                isNull(),
                isNull()
        );
    }

    @Test
    @DisplayName("Correos malformados o con múltiples direcciones son rechazados antes de consultar BD")
    void testExtraerDominio_Malformados() {
        assertNull(service.extraerDominio(null));
        assertNull(service.extraerDominio("   "));
        assertNull(service.extraerDominio("sin-arroba.com"));
        assertNull(service.extraerDominio("uno@gmail.com,otro@gmail.com"));
        assertNull(service.extraerDominio("user@.gmail.com"));
        assertNull(service.extraerDominio("user@localhost"));

        assertFalse(service.esCorreoPermitido("uno@gmail.com;dos@gmail.com"));
        verifyNoInteractions(dao);
    }

    @Test
    @DisplayName("Error en DAO aplica modo fail-closed y rechaza el correo")
    void testEsCorreoPermitido_FailClosedEnErrorBD() {
        when(dao.estaDominioPermitido("gmail.com")).thenThrow(new RuntimeException("DB down"));

        assertFalse(service.esCorreoPermitido("usuario@gmail.com"));
    }
}
