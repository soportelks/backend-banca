package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.v2.domain.entity.BitacoraTrazabilidadEntity;
import com.lksbaas.mx.v2.domain.repository.BitacoraTrazabilidadJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BitacoraTrazabilidadServiceTest {

    @Mock
    private BitacoraTrazabilidadJpaRepository repository;

    @Test
    @DisplayName("Persiste eventos y excepciones en BD recortando valores largos y asignando traceId")
    void debePersistirConRecorteYTraceId() {
        BitacoraTrazabilidadService service = new BitacoraTrazabilidadService(repository);
        String longMsg = "X".repeat(600);

        String traceId = service.registrar(
                "WARN", "SESION", "TAB_NO_AUTORIZADA",
                "5511223344", "CLI-15", "sess-1", "/api/v2/auth/me", "GET",
                401, "10.0.0.1", "Mozilla", longMsg, "Detalle técnico"
        );

        assertNotNull(traceId);
        ArgumentCaptor<BitacoraTrazabilidadEntity> cap = ArgumentCaptor.forClass(BitacoraTrazabilidadEntity.class);
        verify(repository).save(cap.capture());
        BitacoraTrazabilidadEntity saved = cap.getValue();
        assertEquals(traceId, saved.getTraceId());
        assertEquals("WARN", saved.getNivel());
        assertEquals("TAB_NO_AUTORIZADA", saved.getEvento());
        assertEquals(500, saved.getMensaje().length());

        service.registrarError(
                "ERROR_INTERNO", "EXCEPCION_NO_CONTROLADA",
                "5511223344", "CLI-15", "sess-1", "/api/v2/auth/login", "POST",
                500, "10.0.0.1", "Mozilla", new RuntimeException("Error simulado")
        );
        verify(repository, times(2)).save(any());
    }

    @Test
    @DisplayName("Es fail-safe si falla la escritura en BD y no propaga excepciones")
    void esFailSafeAnteFalloBd() {
        BitacoraTrazabilidadService service = new BitacoraTrazabilidadService(repository);
        when(repository.save(any())).thenThrow(new RuntimeException("BD no disponible"));

        String traceId = assertDoesNotThrow(() -> service.registrar(
                "ERROR", "STP", "STP_NO_DISPONIBLE",
                null, null, null, "/api/v2/mfa/autorizar-operacion", "POST",
                502, "10.0.0.1", "JUnit", "Error", null
        ));
        assertNotNull(traceId);
    }
}
