package com.lksbaas.mx.service.security.impl;

import com.lksbaas.mx.dao.security.IBitacoraCorreoDAO;
import com.lksbaas.mx.model.security.BitacoraCorreo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ImplBitacoraCorreoServiceTest {

    @Mock
    private IBitacoraCorreoDAO dao;

    @InjectMocks
    private ImplBitacoraCorreoService service;

    @Test
    @DisplayName("registrarResultado persiste envío exitoso y fallido sin lanzar excepción")
    void testRegistrarResultado_ExitoYFallo() {
        service.registrarResultado("5512345678", "cliente@banca.com", "noreply@banca.com",
                "INICIO_SESION", "Código de Verificación", true, 1, "sol-1", null, false);

        ArgumentCaptor<BitacoraCorreo> captor = ArgumentCaptor.forClass(BitacoraCorreo.class);
        verify(dao).registrar(captor.capture());
        BitacoraCorreo guardado = captor.getValue();
        assertEquals("5512345678", guardado.getIdentificadorUsuario());
        assertEquals("cliente@banca.com", guardado.getCorreoDestino());
        assertEquals("INICIO_SESION", guardado.getTipoCorreo());
        assertEquals("ENVIADO", guardado.getEstado());

        service.registrarResultado("5512345678", "cliente@banca.com", null,
                "TRASPASO", "Código de Verificación", false, 3, "sol-2", "SMTP timeout", false);
        verify(dao, org.mockito.Mockito.times(2)).registrar(captor.capture());
        assertEquals("FALLIDO", captor.getValue().getEstado());
        assertEquals("SMTP timeout", captor.getValue().getDetalleError());
    }

    @Test
    @DisplayName("registrarEnvio tolera fallos del DAO y omite correos vacíos")
    void testRegistrarEnvio_Resiliente() {
        service.registrarResultado("5512345678", "   ", null, "TRASPASO", "A", true, 1, null, null, false);
        verify(dao, never()).registrar(any());

        doThrow(new RuntimeException("DB caída")).when(dao).registrar(any());
        assertDoesNotThrow(() -> service.registrarResultado(
                "5512345678", "cliente@banca.com", null, "TRASPASO", "A", true, 1, null, null, false));
    }
}
