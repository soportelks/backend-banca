package com.lksbaas.mx.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.Request;
import com.lksbaas.mx.model.RequestParam;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.impl.ComprobantesService;
import com.lksbaas.mx.service.impl.ImplPagosMasivosServices;
import com.lksbaas.mx.service.impl.ImplPagosServices;
import com.lksbaas.mx.service.impl.ImplSaldoServices;
import com.lksbaas.mx.service.impl.ImplTraspasosServices;
import com.lksbaas.mx.service.impl.ImplComicionesServices;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;
import com.lksbaas.mx.service.security.TesoreriaResponseSanitizer;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.util.Map;

@RestController
@RequestMapping({"/tesoreria", "/api/tesoreria"})
public class TesoreriaController {
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TesoreriaController.class);
	private static final String TXT_STATUS_500 = "\", \"status\": 500}";
	private static final String MSG_ERROR_INTERNO_GENERICO = "Ocurrió un error interno al procesar la operación";


	private final ImplPagosServices pagosServices;

	private final ImplPagosMasivosServices pagosServicesMasivos;

	private final ComprobantesService comprobantesService;

	private final ImplTraspasosServices traspasos;

	private final ImplSaldoServices saldo;

	private final ImplComicionesServices comiciones;

	@Value("${urlBanca}")
	private String urlBanca;

	@Value("${url-comprobante}")
	private String urlComprobante;

	// Constante de JSON
	private static final String JSON_PROD_CONS = "application/json;charset=UTF-8";
	//
	// Query para mostrar movimientos de cliente
	@Value("${query.tesoreria.sps_mov_historico_cliente_json}")
	private String queryMovHistoricoCliente;

	// Query para mostrar saldo de cliente cuenta ahorro
	@Value("${query.tesoreria.sps_saldomovimientobycliente_json}")
	private String querySaldoAhorroCliente;

	// Query obtener las inversiones de un cliente
	@Value("${query.tesoreria.sps_inversiones_cliente_onboarding}")
	private String queryInversionesCliente;

	// Inversiones
	// Query para obtener plazos de inversion
	@Value("${query.tesoreria.sps_montos_inversion}")
	private String queryMontosInversion;

	// Query para calcular inversiones
	@Value("${query.tesoreria.sps_calcular_inversiones}")
	private String queryCalcularInversiones;

	@Value("${query.tesoreria.sps_creditos_cliente}")
	private String querySPSCreditosClientes;

	@Value("${query.tesoreria.sps_calcula_pago}")
	private String querySPSCalculaPago;

	// Query para calcular inversiones
	@Value("${query.catalogos.sps_recargas}")
	private String querySpsRecargasClientes;

	@Value("${query.onboarding.sps_inmovimientos_json}")
	private String querySPSMovivientoComprobante;

	@Value("${query.onboarding.sps_cliente_clabe_json}")
	private String querySPSClienteTraspaso;

	@Value("${query.tesoreria.sps_edo_cuenta}")
	private String queryEstadoCuenta;

	private final IDinamicoService service;

	private final SeguridadTransaccionalHelper seguridadHelper;

	private final ObjectMapper objectMapper = new ObjectMapper();

	public TesoreriaController(ImplPagosServices pagosServices,
	                           ImplPagosMasivosServices pagosServicesMasivos,
	                           ComprobantesService comprobantesService,
	                           ImplTraspasosServices traspasos,
	                           ImplSaldoServices saldo,
	                           ImplComicionesServices comiciones,
	                           IDinamicoService service,
	                           SeguridadTransaccionalHelper seguridadHelper) {
	    this.pagosServices = pagosServices;
	    this.pagosServicesMasivos = pagosServicesMasivos;
	    this.comprobantesService = comprobantesService;
	    this.traspasos = traspasos;
	    this.saldo = saldo;
	    this.comiciones = comiciones;
	    this.service = service;
	    this.seguridadHelper = seguridadHelper;
	}

	@PostMapping(path = "/get-mov-historico-cliente", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsMovHistoricoCliente(@RequestBody Request request) {
		validarAccesoCliente(request);
		String respuesta = service.execQueryDinamico(request, queryMovHistoricoCliente);
		return TesoreriaResponseSanitizer.sanitizarMovimientosHistoricos(respuesta);
	}

	@PostMapping(path = "/get-saldo-ahorro", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsSaldoAhorroCliente(@RequestBody Request request) {
		validarAccesoCliente(request);
		return service.execQueryDinamico(request, querySaldoAhorroCliente);
	}

	@PostMapping(path = "/get-inversiones-cliente", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsInversionesCliente(@RequestBody Request request) {
		validarAccesoCliente(request);
		return service.execQueryDinamico(request, queryInversionesCliente);
	}

	@PostMapping(path = "/get-montos-inversion", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsMontosInversion(@RequestBody Request request) {
		return service.execQueryDinamico(request, queryMontosInversion);
	}

	@PostMapping(path = "/calcular-inversiones", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String calcularInversiones(@RequestBody Request request) {
		return service.execQueryDinamico(request, queryCalcularInversiones);
	}

	@PostMapping(path = "/get-creditos-clientes", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsCredCliente(@RequestBody Request request) {
		validarAccesoCliente(request);
		return service.execQueryDinamico(request, querySPSCreditosClientes);
	}

	@PostMapping(path = "/get-pagos", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsPagosCliente(@RequestBody Request request) {
		validarAccesoCliente(request);
		return service.execQueryDinamico(request, querySPSCalculaPago);
	}

	@PostMapping(path = "/get-recargas-montos", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsRecargasClientes(@RequestBody Request request) {
		return service.execQueryDinamico(request, querySpsRecargasClientes);
	}

	@PostMapping(path = "/get-info-movimiento", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsMovimientoComprobante(@RequestBody RequestParam request) {
		Prospecto prospecto = seguridadHelper.obtenerProspectoAutenticado();
		if (request != null && request.getDatos() != null) {
			validarAccesoDatos(request.getDatos());
		}
		String respuesta = service.execQueryDinamico1Param(request, querySPSMovivientoComprobante);
		return TesoreriaResponseSanitizer.sanitizarYValidarInfoMovimiento(
				respuesta,
				prospecto != null ? prospecto.getClabe() : null);
	}

	@PostMapping(path = "/get-clave-cliente", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String spsclienteTraspaso(@RequestBody RequestParam request) {
		return service.execQueryDinamico1Param(request, querySPSClienteTraspaso);
	}

	@PostMapping(path = "/genera-estado-cuenta", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String generarEstadoCuenta(@RequestBody Request request) {
		validarAccesoCliente(request);
		return service.execQueryDinamico(request, queryEstadoCuenta);
	}

	@PostMapping("/registrar-spei")
	public ResponseEntity<String> registrarPagoSpei(@RequestBody ObjectNode json) {
		try {
			String responseJson = pagosServices.registrarSPEI(json);
			return ResponseEntity.ok(responseJson);
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + escaparJson(e.getMessage()) + "\"}");
		} catch (IllegalArgumentException e) {
			return ResponseEntity.status(HttpStatus.BAD_REQUEST)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + escaparJson(e.getMessage()) + "\"}");
		} catch (Exception e) {
			log.error("Error en registrar-spei: {}", e.getMessage(), e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body("{\"mensaje\": \"" + MSG_ERROR_INTERNO_GENERICO + TXT_STATUS_500);
		}
	}

	@PostMapping(value = "/registrar-spei-masivos", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<String> registrarPagoSpeiMasivos(@RequestBody ObjectNode json) {
		try {
			String responseJson = pagosServicesMasivos.registrarSPEI(json);
			return ResponseEntity.ok()
					.contentType(MediaType.APPLICATION_JSON)
					.body(responseJson);
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + escaparJson(e.getMessage()) + "\"}");
		} catch (IllegalArgumentException e) {
			return ResponseEntity.status(HttpStatus.BAD_REQUEST)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + escaparJson(e.getMessage()) + "\"}");
		} catch (Exception e) {
			log.error("Error en registrar-spei-masivos: {}", e.getMessage(), e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + MSG_ERROR_INTERNO_GENERICO + TXT_STATUS_500);
		}
	}

	@PostMapping(value = "/consultar-cooldown-dispersion", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<String> consultarCooldownDispersion(@RequestBody ObjectNode json) {
		try {
			String responseJson = pagosServicesMasivos.consultarCooldown(json);
			return ResponseEntity.ok()
					.contentType(MediaType.APPLICATION_JSON)
					.body(responseJson);
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"bloqueado\": false, \"mensaje\": \"" + escaparJson(e.getMessage()) + "\"}");
		} catch (Exception e) {
			log.error("Error en consultar-cooldown-dispersion: {}", e.getMessage(), e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"bloqueado\": false, \"mensaje\": \"" + MSG_ERROR_INTERNO_GENERICO + "\"}");
		}
	}

	@PostMapping(value = "/comprobante-pagos", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<String> comprobantePago(@RequestBody ObjectNode json) {
		try {
			String respuesta = comprobantesService.comprobantePagoSTP(json);
			return ResponseEntity.ok()
					.contentType(MediaType.APPLICATION_JSON)
					.body(respuesta);
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + escaparJson(e.getMessage()) + "\"}");
		} catch (Exception e) {
			log.error("Error en comprobante-pagos: {}", e.getMessage(), e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.contentType(MediaType.APPLICATION_JSON)
					.body("{\"codigo\": \"1\", \"mensaje\": \"" + MSG_ERROR_INTERNO_GENERICO + "\"}");
		}
	}

	@PostMapping("/enviar-email")
	public ResponseEntity<Map<String, String>> comprobantePagoEmail(@RequestBody ObjectNode json) {
		try {
			Map<String, String> respuesta = comprobantesService.enviarComprobantePorEmail(json);
			return ResponseEntity.ok(respuesta);
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
					Map.of("mensaje", e.getMessage()));
		} catch (Exception e) {
			log.error("Error en enviar-email: {}", e.getMessage(), e);
			Map<String, String> errorResponse = Map.of(
					"mensaje", MSG_ERROR_INTERNO_GENERICO);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
		}
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	@PostMapping("/enviar-movimientos-traspaso")
	public ResponseEntity<Map<String, Object>> registMovimientoTraspaso(@RequestBody Map<String, Object> request) {
		try {
			Map<String, Object> resultado = traspasos.procesarMovimientoTraspaso(request);
			if (resultado.containsKey("error")) {
				return ResponseEntity.badRequest().body(resultado);
			}
			return ResponseEntity.ok(TesoreriaResponseSanitizer.sanitizarComisionesCliente(resultado));
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
					Map.of("codigo", 1, "error", e.getMessage(), "mensaje", e.getMessage()));
		} catch (Exception e) {
			log.error("Error en enviar-movimientos-traspaso: {}", e.getMessage(), e);
			return ResponseEntity.internalServerError().body(
					Map.of("codigo", 1, "error", MSG_ERROR_INTERNO_GENERICO));
		}
	}

	@PostMapping(path = "/validar-saldo-ahorro", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public Boolean validarSaldoAhorro(@RequestBody Request request) {
		validarAccesoCliente(request);
		return saldo.validarSaldoAhorro(request);
	}

	@PostMapping("/comiciones-cliente")
	public ResponseEntity<Map<String, Object>> obtenerComisiones(@RequestBody Map<String, String> request) {
		String numeroCliente = request.get("numero_cliente");

		if (numeroCliente == null || numeroCliente.trim().isEmpty()) {
			return ResponseEntity.badRequest().body(
					Map.of("codigo", 1, "mensaje", "El campo 'numero_cliente' es obligatorio"));
		}

		try {
			seguridadHelper.validarPertenenciaCliente(numeroCliente);
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
					Map.of("codigo", 1, "mensaje", e.getMessage()));
		}

		Map<String, Object> resultado = comiciones.obtenerComisionesPorNumeroCliente(numeroCliente);

		int codigo = (int) resultado.get("codigo");
		if (codigo != 0) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND).body(resultado);
		}

		return ResponseEntity.ok(TesoreriaResponseSanitizer.sanitizarComisionesCliente(resultado));
	}

	private void validarAccesoCliente(Request request) {
		if (request != null && request.getDatos() != null) {
			validarAccesoDatos(request.getDatos());
		}
	}

	private void validarAccesoDatos(Object datos) {
		String clienteSolicitado = null;
		if (datos instanceof Map<?, ?> map) {
			Object val = map.get("numero_cliente");
			if (val == null) {
				val = map.get("cve_cliente");
			}
			if (val != null) {
				clienteSolicitado = val.toString();
			}
		} else if (datos instanceof JsonNode node) {
			if (node.hasNonNull("numero_cliente")) {
				clienteSolicitado = node.get("numero_cliente").asText();
			} else if (node.hasNonNull("cve_cliente")) {
				clienteSolicitado = node.get("cve_cliente").asText();
			}
		} else if (datos instanceof String str && str.trim().startsWith("{")) {
			try {
				JsonNode node = objectMapper.readTree(str);
				if (node.hasNonNull("numero_cliente")) {
					clienteSolicitado = node.get("numero_cliente").asText();
				} else if (node.hasNonNull("cve_cliente")) {
					clienteSolicitado = node.get("cve_cliente").asText();
				}
			} catch (Exception ignored) {
				// No es JSON estructurado; se delega sin ID de cliente
			}
		}
		if (clienteSolicitado != null && !clienteSolicitado.isBlank()) {
			seguridadHelper.validarPertenenciaCliente(clienteSolicitado);
		}
	}

	@ExceptionHandler(CodigoSeguridadException.class)
	public ResponseEntity<Map<String, Object>> manejarErrorSeguridad(CodigoSeguridadException e) {
		return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
				Map.of("codigo", 1, "mensaje", e.getMessage()));
	}

	private String escaparJson(String texto) {
		return texto == null ? "" : texto.replace("\\", "\\\\").replace("\"", "\\\"");
	}

}
