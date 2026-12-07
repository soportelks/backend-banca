package com.lksbaas.mx.controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lksbaas.mx.exception.CodigoSeguridadException;
import com.lksbaas.mx.model.Prospecto;
import com.lksbaas.mx.model.RequestParam;
import com.lksbaas.mx.service.IDinamicoService;
import com.lksbaas.mx.service.ProspectoService;
import com.lksbaas.mx.service.security.SeguridadTransaccionalHelper;

@RestController
@RequestMapping("/onboarding")
public class ClientesController {
	private static final String KEY_CONTRASENA = "contrasena";
	private static final String JSON_PROD_CONS = "application/json;charset=UTF-8";

	private final ProspectoService prospecto;
	private final IDinamicoService service;
	private final SeguridadTransaccionalHelper seguridadHelper;

	@Value("${query.onboarding.toggle_sesion_prospecto}")
	private String queryCheckSesion;

	public ClientesController(IDinamicoService service,
	                          ProspectoService prospecto,
	                          SeguridadTransaccionalHelper seguridadHelper) {
	    this.service = service;
	    this.prospecto = prospecto;
	    this.seguridadHelper = seguridadHelper;
	}

	@PostMapping(path = "/update-contacto", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public ResponseEntity<Map<String, Object>> queryUpdateProspectoContacto(@RequestBody Map<String, Object> request) {
		try {
			Prospecto autenticado = seguridadHelper.obtenerProspectoAutenticado();
			String contrasenaNueva = (String) request.get(KEY_CONTRASENA);
			String contrasenaActual = (String) request.get("contrasenaActual");
			return ResponseEntity.ok(
					prospecto.cambiarContrasena(autenticado.getProspectoId(), contrasenaNueva, contrasenaActual));
		} catch (CodigoSeguridadException e) {
			return ResponseEntity.status(HttpStatus.FORBIDDEN)
					.body(Map.of("codigo", 1, "mensaje", e.getMessage()));
		}
	}

	@PostMapping(path = "/check-sesion", consumes = JSON_PROD_CONS, produces = JSON_PROD_CONS)
	public String cambiarSesion(@RequestBody RequestParam request) {
		return service.execQueryDinamico1Param(request, queryCheckSesion);
	}
}