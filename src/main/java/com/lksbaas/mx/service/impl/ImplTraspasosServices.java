package com.lksbaas.mx.service.impl;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.exception.ErrorOperacionException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.security.TipoTransaccionSeguridad;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Array;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class ImplTraspasosServices {

    private static final String KEY_CODIGO = "codigo";
    private static final String KEY_ERROR = "error";
    private static final String KEY_MENSAJE = "mensaje";
    private static final Set<String> CUENTAS_ORIGEN_PERMITIDAS = Set.of("0002", "0003");
    private static final Set<String> CUENTAS_DESTINO_PERMITIDAS = Set.of("0001", "0002", "0003", "0004");

    private final JdbcTemplate jdbcTemplate;
    private final SeguridadTransaccionalHelper seguridadHelper;
    private final ImplSaldoServices saldos;

    @Value("${usuarioTraspasos}")
    private String usuarioTraspasos;

    @Value("${cveSucursal}")
    private String cveSucursal;

    @Value("${cveCaja}")
    private String cveCaja;

    @Value("${zonaMexico:America/Mexico_City}")
    private String zonaMexico;

    public ImplTraspasosServices(JdbcTemplate jdbcTemplate,
                                 SeguridadTransaccionalHelper seguridadHelper,
                                 ImplSaldoServices saldos) {
        this.jdbcTemplate = jdbcTemplate;
        this.seguridadHelper = seguridadHelper;
        this.saldos = saldos;
    }

    /**
     * Ejecuta un traspaso atómico (retiro origen + abono destino) validando OTP de correo,
     * propiedad del cliente autenticado en el JWT y saldo suficiente en servidor.
     */
    @Transactional
    public Map<String, Object> procesarMovimientoTraspaso(Map<String, Object> request) {
        if (request == null) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "Faltan datos obligatorios en la petición.");
        }

        Prospecto prospecto = seguridadHelper.obtenerProspectoAutenticado();
        String cveClienteOrigen = prospecto.getNumeroCliente().trim();

        String tokenAutorizacion = request.get("tokenAutorizacion") != null
                ? request.get("tokenAutorizacion").toString()
                : null;
        if (tokenAutorizacion == null || tokenAutorizacion.trim().isEmpty()) {
            throw new CodigoSeguridadException("Se requiere autorización con código de Google Authenticator.");
        }

        BigDecimal monto = parsearMontoValido(request.get("monto"));
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "El monto del traspaso debe ser mayor a cero.");
        }

        String tipoCuentaOrigen = Objects.requireNonNullElse(request.get("tipoCuentaOrigen"), "0002").toString().trim();
        String tipoCuentaDestino = Objects.requireNonNullElse(request.get("tipoCuentaDestino"), "").toString().trim();

        if (!CUENTAS_ORIGEN_PERMITIDAS.contains(tipoCuentaOrigen)) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "Tipo de cuenta origen inválido.");
        }
        if (!CUENTAS_DESTINO_PERMITIDAS.contains(tipoCuentaDestino)) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "Tipo de cuenta destino inválido.");
        }

        Object cveDestinoObj = request.get("cveClienteDestino");
        String cveClienteDestino = cveDestinoObj != null && !cveDestinoObj.toString().isBlank()
                ? cveDestinoObj.toString().trim()
                : cveClienteOrigen;

        if (cveClienteOrigen.equals(cveClienteDestino) && tipoCuentaOrigen.equals(tipoCuentaDestino)) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "La cuenta origen y destino no pueden ser iguales.");
        }

        String payloadCanonica = SeguridadTransaccionalHelper.construirPayloadTraspaso(
                cveClienteOrigen, tipoCuentaOrigen, cveClienteDestino, tipoCuentaDestino, monto);
        seguridadHelper.exigirYConsumirAutorizacion(TipoTransaccionSeguridad.TRASPASO, tokenAutorizacion, payloadCanonica);

        int accionSaldo = "0003".equals(tipoCuentaOrigen) ? 3 : 1;
        if (!saldos.validarSaldoCliente(cveClienteOrigen, monto, accionSaldo)) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "Saldo insuficiente para esta operación.");
        }

        String fechaOperacion = LocalDate.now(ZoneId.of(zonaMexico != null && !zonaMexico.isBlank() ? zonaMexico : "America/Mexico_City")).toString();
        String montoTexto = monto.toPlainString();

        String resultadoRetiro = ejecutarMovimiento(cveClienteOrigen, "02", tipoCuentaOrigen, montoTexto, fechaOperacion);
        if (extraerCodigoResultado(resultadoRetiro) != 0) {
            return Map.of(KEY_CODIGO, 1, KEY_ERROR, "No se pudo realizar el retiro en la cuenta origen.", "resultado", resultadoRetiro);
        }

        String resultadoAbono = ejecutarMovimiento(cveClienteDestino, "01", tipoCuentaDestino, montoTexto, fechaOperacion);
        if (extraerCodigoResultado(resultadoAbono) != 0) {
            throw new ErrorOperacionException("Error al abonar en la cuenta destino; se revierte el traspaso.");
        }

        return Map.of(
                KEY_CODIGO, 0,
                KEY_MENSAJE, "Traspaso registrado con éxito",
                "resultado", resultadoAbono,
                "retiro", resultadoRetiro);
    }

    private BigDecimal parsearMontoValido(Object montoObj) {
        if (montoObj == null) {
            return null;
        }
        try {
            return new BigDecimal(montoObj.toString().trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String ejecutarMovimiento(String cveCliente, String codigoPago, String codigoCuenta,
                                      String monto, String fechaOperacion) {
        String[][] movimientosArray = new String[][]{
                {"03", codigoPago, codigoCuenta, monto, null, "0", null, null, null, null, fechaOperacion}
        };

        String resultado = jdbcTemplate.execute((Connection connection) -> {
            try {
                Array pgArray = connection.createArrayOf("text", movimientosArray);
                return jdbcTemplate.queryForObject(
                        "SELECT tesoreria.spi_movimientocaja(?, ?, ?, ?, ?)",
                        String.class, cveCliente, usuarioTraspasos, cveSucursal, cveCaja, pgArray);
            } catch (SQLException e) {
                throw new ErrorOperacionException("Error al procesar la consulta SQL", e);
            }
        });

        if (resultado == null || resultado.trim().isEmpty()) {
            throw new ErrorOperacionException("La consulta no devolvió resultados.");
        }
        return resultado.replaceAll("\\[\\d+:\\d+\\]=\\{|\\{|\\}", "").trim();
    }

    private int extraerCodigoResultado(String resultadoLimpio) {
        try {
            String primerValor = resultadoLimpio.split(",")[0].trim();
            return Integer.parseInt(primerValor);
        } catch (Exception e) {
            return -1;
        }
    }
}
