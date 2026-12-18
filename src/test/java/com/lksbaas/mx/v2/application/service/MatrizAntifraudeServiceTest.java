package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.v2.domain.entity.MatrizLimitesClienteEntity;
import com.lksbaas.mx.v2.domain.repository.MatrizLimitesClienteJpaRepository;
import com.lksbaas.mx.v2.domain.repository.RegistroOperacionAntifraudeJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MatrizAntifraudeServiceTest {

    @Mock
    private MatrizLimitesClienteJpaRepository limitesRepository;

    @Mock
    private RegistroOperacionAntifraudeJpaRepository registroRepository;

    @Mock
    private BitacoraTrazabilidadService trazabilidadService;

    private MatrizAntifraudeService service;

    @BeforeEach
    void setUp() {
        service = new MatrizAntifraudeService(
                limitesRepository, registroRepository, trazabilidadService, "America/Mexico_City");
    }

    @Test
    @DisplayName("Usa límites personalizados por cliente cuando existen, o cae a DEFAULT")
    void resuelveLimitesPorClienteYFallbackDefault() {
        MatrizLimitesClienteEntity vip = new MatrizLimitesClienteEntity();
        vip.setNumeroCliente("77");
        vip.setMontoMaxOperacionIndividual(new BigDecimal("100000.00"));
        vip.setMontoMaxDiarioIndividual(new BigDecimal("300000.00"));
        vip.setMaxOperacionesDiaIndividual(10);
        vip.setVentanaDuplicadoMinutos(5);

        when(limitesRepository.findByNumeroClienteAndActivoTrue("77")).thenReturn(Optional.of(vip));
        when(registroRepository.countOperacionesDiarias(eq("77"), eq("INDIVIDUAL"), any(LocalDate.class)))
                .thenReturn(1L);
        when(registroRepository.sumMontoDiario(eq("77"), eq("INDIVIDUAL"), any(LocalDate.class)))
                .thenReturn(new BigDecimal("50000.00"));
        when(registroRepository.existsDuplicadoReciente(eq("77"), eq("INDIVIDUAL"), anyString(), any()))
                .thenReturn(false);

        assertDoesNotThrow(() ->
                service.validarOperacionIndividual("77", "012180015499143465", new BigDecimal("25000.00")));

        // Supera límite individual personalizado de 100k aunque default sea 500k
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                service.validarOperacionIndividual("77", "012180015499143465", new BigDecimal("120000.00")));
        assertTrue(ex.getMessage().contains("límite máximo permitido por operación"));
        verify(trazabilidadService).registrar(
                eq("WARN"), eq("ANTIFRAUDE"), eq("MONTO_MAX_OPERACION_EXCEDIDO"),
                isNull(), eq("77"), isNull(), anyString(), eq("POST"), eq(400),
                isNull(), isNull(), anyString(), anyString());
    }

    @Test
    @DisplayName("Bloquea transferencia individual que excede acumulado diario, número diario o ventana de duplicado")
    void bloqueaAcumuladoDiarioConteoYDuplicado() {
        MatrizLimitesClienteEntity def = new MatrizLimitesClienteEntity();
        def.setNumeroCliente("DEFAULT");
        def.setMontoMaxOperacionIndividual(new BigDecimal("500000.00"));
        def.setMontoMaxDiarioIndividual(new BigDecimal("600000.00"));
        def.setMaxOperacionesDiaIndividual(3);
        def.setVentanaDuplicadoMinutos(5);

        when(limitesRepository.findByNumeroClienteAndActivoTrue("10")).thenReturn(Optional.empty());
        when(limitesRepository.findByNumeroClienteAndActivoTrue("DEFAULT")).thenReturn(Optional.of(def));

        // 1. Tope de operaciones diarias alcanzado
        when(registroRepository.countOperacionesDiarias(eq("10"), eq("INDIVIDUAL"), any(LocalDate.class)))
                .thenReturn(3L);
        IllegalArgumentException exConteo = assertThrows(IllegalArgumentException.class, () ->
                service.validarOperacionIndividual("10", "012180015499143465", new BigDecimal("1000.00")));
        assertTrue(exConteo.getMessage().contains("límite diario de 3"));

        // 2. Excede acumulado diario
        when(registroRepository.countOperacionesDiarias(eq("10"), eq("INDIVIDUAL"), any(LocalDate.class)))
                .thenReturn(1L);
        when(registroRepository.sumMontoDiario(eq("10"), eq("INDIVIDUAL"), any(LocalDate.class)))
                .thenReturn(new BigDecimal("550000.00"));
        IllegalArgumentException exDiario = assertThrows(IllegalArgumentException.class, () ->
                service.validarOperacionIndividual("10", "012180015499143465", new BigDecimal("60000.00")));
        assertTrue(exDiario.getMessage().contains("límite diario permitido"));

        // 3. Bloqueo por transferencia idéntica en ventana corta
        when(registroRepository.sumMontoDiario(eq("10"), eq("INDIVIDUAL"), any(LocalDate.class)))
                .thenReturn(new BigDecimal("10000.00"));
        when(registroRepository.existsDuplicadoReciente(eq("10"), eq("INDIVIDUAL"), anyString(), any()))
                .thenReturn(true);
        IllegalArgumentException exDup = assertThrows(IllegalArgumentException.class, () ->
                service.validarOperacionIndividual("10", "012180015499143465", new BigDecimal("10000.00")));
        assertTrue(exDup.getMessage().contains("transferencia idéntica reciente"));
    }

    @Test
    @DisplayName("Bloquea dispersión masiva por duplicados en lote, monto máximo por lote o lotes diarios")
    void validaLimitesMasivosYDuplicadosEnLote() {
        MatrizLimitesClienteEntity def = new MatrizLimitesClienteEntity();
        def.setNumeroCliente("DEFAULT");
        def.setMontoMaxLoteMasivo(new BigDecimal("50000.00"));
        def.setMontoMaxDiarioMasivo(new BigDecimal("100000.00"));
        def.setMaxLotesDiaMasivo(2);
        def.setMaxOrdenesPorLoteMasivo(250);
        def.setBloquearDuplicadosEnLote(true);

        when(limitesRepository.findByNumeroClienteAndActivoTrue("10")).thenReturn(Optional.empty());
        when(limitesRepository.findByNumeroClienteAndActivoTrue("DEFAULT")).thenReturn(Optional.of(def));

        // 1. Excede monto máximo por lote
        List<MatrizAntifraudeService.OrdenMasivaItem> loteGrande = List.of(
                new MatrizAntifraudeService.OrdenMasivaItem("012180015499143465", new BigDecimal("60000.00"), "NOMINA")
        );
        IllegalArgumentException exLote = assertThrows(IllegalArgumentException.class, () ->
                service.validarLoteMasivo("10", loteGrande, new BigDecimal("60000.00")));
        assertTrue(exLote.getMessage().contains("máximo por dispersión"));

        // 2. Duplicado exacto dentro del mismo lote
        when(registroRepository.countOperacionesDiarias(eq("10"), eq("MASIVO"), any(LocalDate.class)))
                .thenReturn(0L);
        when(registroRepository.sumMontoDiario(eq("10"), eq("MASIVO"), any(LocalDate.class)))
                .thenReturn(BigDecimal.ZERO);

        List<MatrizAntifraudeService.OrdenMasivaItem> loteDuplicado = List.of(
                new MatrizAntifraudeService.OrdenMasivaItem("012180015499143465", new BigDecimal("5000.00"), "NOMINA QNA 23"),
                new MatrizAntifraudeService.OrdenMasivaItem("012180015499143465", new BigDecimal("5000.00"), "nomina qna 23")
        );
        IllegalArgumentException exDupLote = assertThrows(IllegalArgumentException.class, () ->
                service.validarLoteMasivo("10", loteDuplicado, new BigDecimal("10000.00")));
        assertTrue(exDupLote.getMessage().contains("duplicados exactos"));
    }
}
