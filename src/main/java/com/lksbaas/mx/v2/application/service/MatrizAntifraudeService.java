package com.lksbaas.mx.v2.application.service;

import com.lksbaas.mx.v2.domain.entity.MatrizLimitesClienteEntity;
import com.lksbaas.mx.v2.domain.entity.RegistroOperacionAntifraudeEntity;
import com.lksbaas.mx.v2.domain.repository.MatrizLimitesClienteJpaRepository;
import com.lksbaas.mx.v2.domain.repository.RegistroOperacionAntifraudeJpaRepository;
import com.lksbaas.mx.v2.infrastructure.crypto.HashUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Motor antifraude basado en matriz configurable por cliente:
 * - Límite máximo por operación individual y por lote masivo.
 * - Acumulado máximo diario (individual y masivo).
 * - Máximo número de transferencias/lotes por día.
 * - Bloqueo de transferencias duplicadas en ventana corta y duplicados dentro de un mismo lote.
 */
@Service
public class MatrizAntifraudeService {

    public static final String FLUJO_INDIVIDUAL = "INDIVIDUAL";
    public static final String FLUJO_MASIVO = "MASIVO";
    public static final String CLIENTE_DEFAULT = "DEFAULT";
    private static final int LIMITE_DURO_ORDENES_LOTE = 250;

    private static final Logger log = LoggerFactory.getLogger(MatrizAntifraudeService.class);

    private final MatrizLimitesClienteJpaRepository limitesRepository;
    private final RegistroOperacionAntifraudeJpaRepository registroRepository;
    private final BitacoraTrazabilidadService trazabilidadService;
    private final ZoneId zonaHoraria;

    public MatrizAntifraudeService(
            MatrizLimitesClienteJpaRepository limitesRepository,
            RegistroOperacionAntifraudeJpaRepository registroRepository,
            BitacoraTrazabilidadService trazabilidadService) {
        this(limitesRepository, registroRepository, trazabilidadService, "America/Mexico_City");
    }

    @Autowired
    public MatrizAntifraudeService(
            MatrizLimitesClienteJpaRepository limitesRepository,
            RegistroOperacionAntifraudeJpaRepository registroRepository,
            @Autowired(required = false) BitacoraTrazabilidadService trazabilidadService,
            @Value("${zonaMexico:America/Mexico_City}") String zonaMexico) {
        this.limitesRepository = limitesRepository;
        this.registroRepository = registroRepository;
        this.trazabilidadService = trazabilidadService;
        this.zonaHoraria = ZoneId.of(zonaMexico != null && !zonaMexico.isBlank() ? zonaMexico : "America/Mexico_City");
    }

    public record OrdenMasivaItem(
            String cuentaBeneficiario,
            BigDecimal monto,
            String conceptoPago
    ) {
    }

    public MatrizLimitesClienteEntity obtenerLimitesAplicables(String numeroCliente) {
        if (numeroCliente != null && !numeroCliente.isBlank()) {
            var especifico = limitesRepository.findByNumeroClienteAndActivoTrue(numeroCliente.trim());
            if (especifico.isPresent()) {
                return especifico.get();
            }
        }
        return limitesRepository.findByNumeroClienteAndActivoTrue(CLIENTE_DEFAULT)
                .orElseGet(MatrizLimitesClienteEntity::new);
    }

    public void validarOperacionIndividual(String numeroCliente, String cuentaBeneficiario, BigDecimal monto) {
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("El monto de la transferencia debe ser mayor a cero.");
        }
        String cliente = normalizarCliente(numeroCliente);
        String cuenta = cuentaBeneficiario != null ? cuentaBeneficiario.trim() : "";
        BigDecimal montoEscala = monto.setScale(2, RoundingMode.HALF_UP);
        MatrizLimitesClienteEntity limites = obtenerLimitesAplicables(cliente);

        if (limites.getMontoMaxOperacionIndividual() != null
                && montoEscala.compareTo(limites.getMontoMaxOperacionIndividual()) > 0) {
            rechazar(cliente, FLUJO_INDIVIDUAL,
                    "MONTO_MAX_OPERACION_EXCEDIDO",
                    "El monto supera el límite máximo permitido por operación (" + formatearMxn(limites.getMontoMaxOperacionIndividual()) + ").");
        }

        LocalDate hoy = LocalDate.now(zonaHoraria);
        if (limites.getMaxOperacionesDiaIndividual() > 0) {
            long opsHoy = registroRepository.countOperacionesDiarias(cliente, FLUJO_INDIVIDUAL, hoy);
            if (opsHoy >= limites.getMaxOperacionesDiaIndividual()) {
                rechazar(cliente, FLUJO_INDIVIDUAL,
                        "MAX_OPERACIONES_DIA_EXCEDIDO",
                        "Alcanzaste el límite diario de " + limites.getMaxOperacionesDiaIndividual() + " transferencias individuales.");
            }
        }

        if (limites.getMontoMaxDiarioIndividual() != null) {
            BigDecimal acumuladoHoy = safeAmount(registroRepository.sumMontoDiario(cliente, FLUJO_INDIVIDUAL, hoy));
            if (acumuladoHoy.add(montoEscala).compareTo(limites.getMontoMaxDiarioIndividual()) > 0) {
                rechazar(cliente, FLUJO_INDIVIDUAL,
                        "MONTO_MAX_DIARIO_EXCEDIDO",
                        "Esta operación excede tu límite diario permitido (" + formatearMxn(limites.getMontoMaxDiarioIndividual()) + ").");
            }
        }

        if (limites.getVentanaDuplicadoMinutos() > 0 && !cuenta.isEmpty()) {
            String huella = generarHuellaIndividual(cliente, cuenta, montoEscala);
            LocalDateTime desde = LocalDateTime.now(zonaHoraria).minusMinutes(limites.getVentanaDuplicadoMinutos());
            if (registroRepository.existsDuplicadoReciente(cliente, FLUJO_INDIVIDUAL, huella, desde)) {
                rechazar(cliente, FLUJO_INDIVIDUAL,
                        "TRANSFERENCIA_DUPLICADA_VENTANA",
                        "Detectamos una transferencia idéntica reciente a la misma cuenta por " + formatearMxn(montoEscala)
                                + ". Espera " + limites.getVentanaDuplicadoMinutos() + " minuto(s) antes de reintentar.");
            }
        }
    }

    @Transactional
    public void registrarOperacionIndividualExitosa(String numeroCliente, String cuentaBeneficiario, BigDecimal monto) {
        try {
            String cliente = normalizarCliente(numeroCliente);
            String cuenta = cuentaBeneficiario != null ? cuentaBeneficiario.trim() : "";
            BigDecimal montoEscala = safeAmount(monto).setScale(2, RoundingMode.HALF_UP);

            RegistroOperacionAntifraudeEntity registro = new RegistroOperacionAntifraudeEntity();
            registro.setNumeroCliente(cliente);
            registro.setTipoFlujo(FLUJO_INDIVIDUAL);
            registro.setCuentaBeneficiario(cuenta.length() > 30 ? cuenta.substring(0, 30) : cuenta);
            registro.setMonto(montoEscala);
            registro.setCantidadOrdenes(1);
            registro.setHuellaDuplicado(generarHuellaIndividual(cliente, cuenta, montoEscala));
            registro.setEstado("COMPLETADA");
            registro.setFechaOperacion(LocalDate.now(zonaHoraria));
            registro.setFechaRegistro(LocalDateTime.now(zonaHoraria));
            registroRepository.save(registro);
        } catch (Exception e) {
            log.warn("No se pudo persistir registro antifraude individual para cliente {}: {}", numeroCliente, e.getMessage());
        }
    }

    public void validarLoteMasivo(String numeroCliente, List<OrdenMasivaItem> ordenes, BigDecimal montoTotal) {
        if (ordenes == null || ordenes.isEmpty()) {
            throw new IllegalArgumentException("La lista de pagos se encuentra vacía.");
        }
        String cliente = normalizarCliente(numeroCliente);
        BigDecimal totalEscala = safeAmount(montoTotal).setScale(2, RoundingMode.HALF_UP);
        MatrizLimitesClienteEntity limites = obtenerLimitesAplicables(cliente);

        int maxOrdenesPermitidas = limites.getMaxOrdenesPorLoteMasivo() > 0
                ? Math.min(LIMITE_DURO_ORDENES_LOTE, limites.getMaxOrdenesPorLoteMasivo())
                : LIMITE_DURO_ORDENES_LOTE;
        if (ordenes.size() > maxOrdenesPermitidas) {
            rechazar(cliente, FLUJO_MASIVO,
                    "LOTE_MAX_ORDENES_EXCEDIDO",
                    "El lote supera el máximo permitido de " + maxOrdenesPermitidas + " órdenes para tu cuenta.");
        }

        if (limites.getMontoMaxLoteMasivo() != null
                && totalEscala.compareTo(limites.getMontoMaxLoteMasivo()) > 0) {
            rechazar(cliente, FLUJO_MASIVO,
                    "MONTO_MAX_LOTE_EXCEDIDO",
                    "El monto total del lote (" + formatearMxn(totalEscala)
                            + ") excede el máximo por dispersión (" + formatearMxn(limites.getMontoMaxLoteMasivo()) + ").");
        }

        LocalDate hoy = LocalDate.now(zonaHoraria);
        if (limites.getMaxLotesDiaMasivo() > 0) {
            long lotesHoy = registroRepository.countOperacionesDiarias(cliente, FLUJO_MASIVO, hoy);
            if (lotesHoy >= limites.getMaxLotesDiaMasivo()) {
                rechazar(cliente, FLUJO_MASIVO,
                        "MAX_LOTES_DIA_EXCEDIDO",
                        "Alcanzaste el máximo diario de " + limites.getMaxLotesDiaMasivo() + " dispersiones masivas.");
            }
        }

        if (limites.getMontoMaxDiarioMasivo() != null) {
            BigDecimal acumuladoMasivoHoy = safeAmount(registroRepository.sumMontoDiario(cliente, FLUJO_MASIVO, hoy));
            if (acumuladoMasivoHoy.add(totalEscala).compareTo(limites.getMontoMaxDiarioMasivo()) > 0) {
                rechazar(cliente, FLUJO_MASIVO,
                        "MONTO_MAX_DIARIO_MASIVO_EXCEDIDO",
                        "Esta dispersión supera el acumulado diario masivo permitido ("
                                + formatearMxn(limites.getMontoMaxDiarioMasivo()) + ").");
            }
        }

        if (limites.isBloquearDuplicadosEnLote()) {
            Set<String> huellasLote = new HashSet<>();
            for (int i = 0; i < ordenes.size(); i++) {
                OrdenMasivaItem item = ordenes.get(i);
                String cuenta = item.cuentaBeneficiario() != null ? item.cuentaBeneficiario().trim() : "";
                BigDecimal montoItem = safeAmount(item.monto()).setScale(2, RoundingMode.HALF_UP);
                String concepto = item.conceptoPago() != null
                        ? item.conceptoPago().trim().toUpperCase(Locale.ROOT)
                        : "";
                String huellaFila = cuenta + "|" + montoItem.toPlainString() + "|" + concepto;
                if (!huellasLote.add(huellaFila)) {
                    rechazar(cliente, FLUJO_MASIVO,
                            "DUPLICADO_EN_LOTE",
                            "El archivo contiene pagos duplicados exactos a la cuenta " + cuenta
                                    + " por " + formatearMxn(montoItem) + " (fila " + (i + 1) + ").");
                }
            }
        }
    }

    @Transactional
    public void registrarLoteMasivoExitoso(String numeroCliente,
                                           String idempotencyKey,
                                           int ordenesExitosas,
                                           BigDecimal montoTotal) {
        try {
            String cliente = normalizarCliente(numeroCliente);
            BigDecimal totalEscala = safeAmount(montoTotal).setScale(2, RoundingMode.HALF_UP);

            RegistroOperacionAntifraudeEntity registro = new RegistroOperacionAntifraudeEntity();
            registro.setNumeroCliente(cliente);
            registro.setTipoFlujo(FLUJO_MASIVO);
            registro.setCuentaBeneficiario(null);
            registro.setMonto(totalEscala);
            registro.setCantidadOrdenes(Math.max(1, ordenesExitosas));
            registro.setHuellaDuplicado(idempotencyKey != null ? HashUtil.sha256Hex(idempotencyKey) : null);
            registro.setEstado("COMPLETADA");
            registro.setFechaOperacion(LocalDate.now(zonaHoraria));
            registro.setFechaRegistro(LocalDateTime.now(zonaHoraria));
            registroRepository.save(registro);
        } catch (Exception e) {
            log.warn("No se pudo persistir registro antifraude masivo para cliente {}: {}", numeroCliente, e.getMessage());
        }
    }

    private void rechazar(String numeroCliente, String flujo, String evento, String mensaje) {
        if (trazabilidadService != null) {
            trazabilidadService.registrar(
                    "WARN", "ANTIFRAUDE", evento,
                    null, numeroCliente, null,
                    FLUJO_MASIVO.equals(flujo) ? "/tesoreria/registrar-spei-masivos" : "/tesoreria/registrar-spei",
                    "POST", 400, null, null, mensaje, "Flujo=" + flujo
            );
        }
        throw new IllegalArgumentException(mensaje);
    }

    private String generarHuellaIndividual(String numeroCliente, String cuentaBeneficiario, BigDecimal monto) {
        return HashUtil.sha256Hex(numeroCliente + "|" + cuentaBeneficiario + "|" + monto.toPlainString());
    }

    private String normalizarCliente(String numeroCliente) {
        if (numeroCliente == null || numeroCliente.isBlank()) {
            throw new IllegalArgumentException("Cliente inválido para validación antifraude.");
        }
        return numeroCliente.trim();
    }

    private BigDecimal safeAmount(BigDecimal val) {
        return val != null ? val : BigDecimal.ZERO;
    }

    private String formatearMxn(BigDecimal monto) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(new Locale("es", "MX"));
        return nf.format(monto != null ? monto : BigDecimal.ZERO);
    }
}
