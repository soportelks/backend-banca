# Documentación Técnica — Backend (`backend-banca` / `ms-onboarding`)

> **Stack:** Java 17 · Spring Boot 3.5.16 · Spring Security 6 · JJWT 0.12.6 · PostgreSQL · JUnit 5 (132 pruebas) · Docker Non-Root (`UID 10001`)

---

## 1. Arquitectura General

El microservicio `ms-onboarding` provee la API REST de autenticación v2, autorización MFA transaccional, matriz antifraude, resiliencia ante caídas de base de datos, consultas sanitizadas de tesorería y dispersión SPEI individual/masiva contra STP:

- **Controladores activos:**
  - `com.lksbaas.mx.v2.api.controller.AuthV2Controller` (`/api/v2/auth/**`)
  - `com.lksbaas.mx.v2.api.controller.MfaOperacionesV2Controller` (`/api/v2/mfa/**`)
  - `com.lksbaas.mx.v2.api.controller.HealthV2Controller` (`/api/v2/health`)
  - `com.lksbaas.mx.controller.TesoreriaController` (`/tesoreria/**`, `/api/tesoreria/**`)
  - `com.lksbaas.mx.controller.CatalogosController` (`/catalogo/**`, `/api/catalogo/**`)
- **Endpoints legacy retirados:** Se eliminaron `AuthController`, `OtpController`, `ClientesController`, `CodigoSeguridadController` (`/seguridad/codigo/*`) y `TransaccionesController` (`/transaccion/inversion`). `ICodigoSeguridadService` / `ImplCodigoSeguridadService` permanecen únicamente para uso interno del enrolamiento MFA por correo.

---

## 2. Catálogo de Endpoints REST

### 2.1 Autenticación, MFA y Salud (`/api/v2/**`)

| Método | Ruta | Acceso | Comportamiento |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v2/auth/login` | Público (`RateLimitFilter`) | Valida entrada estricta (`ValidadorAuthInput`), verifica bloqueo (`7` fallos -> `"Tu cuenta fue suspendida temporalmente, contacta con soporte."`), alerta por correo al `5°` fallo, valida BCrypt (`cost 12`), verifica TOTP o inicia enrolamiento por correo, reemplaza sesión anterior y fija cookie `rdam_rt` (`HttpOnly; SameSite=Strict`). |
| `POST` | `/api/v2/auth/mfa/enrolar/verificar-correo` | Público (`RateLimitFilter`) | Valida código enviado al correo, cifra secreto TOTP con AES-256-GCM y devuelve `otpauthUri`. |
| `POST` | `/api/v2/auth/mfa/enrolar/confirmar` | Público (`RateLimitFilter`) | Verifica el primer código TOTP de 6 dígitos, activa `totp_activo = true`, emite sesión v2 y fija cookie `rdam_rt`. |
| `POST` | `/api/v2/auth/refresh` | Público (`RateLimitFilter`) | Lee cookie `HttpOnly` `rdam_rt`, valida `X-Tab-Id` y estado `ACTIVA`, rota `refreshToken` y `jti_actual`. Expira la cookie si falla o fue desplazada (`401 SESION_REEMPLAZADA`). |
| `GET` | `/api/v2/auth/me` | JWT v2 | Retorna perfil resumido (`PerfilUsuarioV2Response`) sin credenciales ni secretos internos. |
| `GET` | `/api/v2/auth/session-status` | JWT v2 | Confirma vigencia de la sesión de la pestaña actual. |
| `POST` | `/api/v2/auth/cambiar-contrasena` | JWT v2 (`FULL` o `PASSWORD_CHANGE_REQUIRED`) | Aplica política fuerte (8–64 chars). En cambio voluntario (`FULL`) exige código TOTP válido (`TOTP_REQUERIDO` si falta); en cambio forzado conserva validación de contraseña actual. Revoca sesiones activas y expira cookie `rdam_rt`. |
| `POST` | `/api/v2/auth/logout` | JWT v2 | Marca la sesión como `REVOCADA` y expira cookie `rdam_rt` (`Max-Age=0`). |
| `POST` | `/api/v2/mfa/autorizar-operacion` | JWT v2 (`FULL`) | Valida TOTP anti-replay (bloqueo 15 min tras 5 fallos) y emite `tokenAutorizacion` UUID ligado a `(prospectoId, numeroCliente, sessionId, tipoOperacion, payloadHash)` (`payloadCanonica` hasta 16,384 chars, TTL `120 s`). |
| `GET` | `/api/v2/health` | Público | Retorna `200 UP` o `503 DEGRADED` según `DatabaseResilienceService`. |

### 2.2 Tesorería y Catálogos (`/tesoreria/**`, `/catalogo/**`)

| Método | Ruta | Controles aplicados |
| :--- | :--- | :--- |
| `POST` | `/tesoreria/get-saldo-ahorro` | JWT v2 + anti-IDOR `validarAccesoCliente`. |
| `POST` | `/tesoreria/comiciones-cliente` | JWT v2 + anti-IDOR + proyección `TesoreriaResponseSanitizer` (`estatus`, `saldo_minimo`, `comision_spei`). |
| `POST` | `/tesoreria/get-mov-historico-cliente` | JWT v2 + anti-IDOR + `TesoreriaResponseSanitizer` (7 campos públicos; omite `clave_t_mov`). |
| `POST` | `/tesoreria/get-info-movimiento` | JWT v2 + pertenencia por CLABE autenticada + `TesoreriaResponseSanitizer` (10 campos públicos). |
| `POST` | `/tesoreria/comprobante-pagos` | JWT v2 + pertenencia en `spei.orden` antes de firmar con `prod_rdam.pem` y consultar STP. |
| `POST` | `/tesoreria/registrar-spei` | JWT v2 + `ValidadorSpeiInput` + verificación y consumo atómico de token TOTP con `payloadHash` + `MatrizAntifraudeService` + comisión/saldo en servidor antes de STP. |
| `POST` | `/tesoreria/registrar-spei-masivos` | JWT v2 + `ValidadorSpeiInput` (<=250 órdenes) + verificación y consumo atómico de token TOTP con `payloadHash` del lote + `MatrizAntifraudeService` + cooldown 10 min + idempotencia (`spei.lote_dispersion`) + validación de saldo total antes de STP. |
| `POST` | `/tesoreria/enviar-movimientos-traspaso` | JWT v2 + consumo atómico de token TOTP con `payloadHash` + anti-IDOR + saldo. |
| `GET` | `/catalogo/instituciones` / `/catalogo/fecha-operacion` | JWT v2. |

---

## 3. Esquema de Seguridad y Matriz Antifraude (`seguridad.*`)

Definido en `src/main/resources/db/schema-v2-seguridad-mfa.sql` e inicializado al arranque en `DatabaseInitializer.java`:

| Tabla | Propósito |
| :--- | :--- |
| `seguridad.usuario_mfa_totp` | Secreto TOTP cifrado con AES-256-GCM (`secreto_cifrado`, `iv_gcm`), control anti-replay (`ultimo_paso_usado`) y bloqueo de 15 min al 5.° error. |
| `seguridad.sesion_usuario` | Sesión única por usuario/pestaña (`session_id`, `jti_actual`, `refresh_token_hash`, `tab_id_hash`, `estado`: `ACTIVA`, `REEMPLAZADA`, `REVOCADA`). |
| `seguridad.autorizacion_operacion` | Tokens transaccionales de un solo uso con `payload_hash` (SHA-256), `session_id`, `numero_cliente` y `expira_en`. |
| `seguridad.challenge_mfa` | Retos temporales para verificación de correo en el enrolamiento TOTP. |
| `seguridad.control_acceso_usuario` | Contador de fallos en login, alerta al 5.° fallo y suspensión al 7.° (`activo = FALSE`). |
| `seguridad.bitacora_accesos` / `seguridad.bitacora_trazabilidad` | Auditoría persistente de accesos, rechazos HTTP, excepciones y eventos `ANTIFRAUDE`. |
| `seguridad.matriz_limites_cliente` | Límites configurables por `numero_cliente` con perfil `'DEFAULT'` (`500,000` op individual, `2,000,000` diario ind., `50` ops/día, `5` min duplicado; `5,000,000` lote masivo, `15,000,000` diario masivo, `5` lotes/día, `250` órdenes/lote). |
| `seguridad.registro_operacion_antifraude` | Registro diario de operaciones confirmadas para cálculo de topes diarios y detección de duplicados. |

---

## 4. Resiliencia a Base de Datos y Pasarela STP

- **Reconexión automática (`DatabaseResilienceService` + `SchedulingConfig`):** HikariCP configurado con `initialization-fail-timeout=-1` y timeouts fail-fast; sonda `SELECT 1` cada `10000 ms` con `softEvictConnections()` para auto-recuperación sin caída del servicio ni invalidación de sesiones activas (`503 SERVICIO_BD_NO_DISPONIBLE`).
- **Desacoplamiento STP (`StpGatewayClient`):** Interfaz `StpGatewayClient` con implementaciones `HttpStpGatewayClient` (producción, firma `SHA256withRSA` con `prod_rdam.pem`) y `EmulatedStpGatewayClient` (modo prueba cuando `stp.emulacion.enabled=true`).

---

## 5. Variables de Entorno, Pruebas y Contenedor Docker

| Variable | Uso |
| :--- | :--- |
| `SPRING_DATASOURCE_URL` / `USERNAME` / `PASSWORD` | Conexión PostgreSQL (usuario de mínimos privilegios). |
| `SECURITY_JWT_SECRET` / `SECURITY_JWT_PREVIOUS_SECRET` | Llave HS512 vigente y llave previa para rotación sin caída de sesiones. |
| `SECURITY_MFA_AES_KEY` | Llave AES-256-GCM para cifrado de secretos TOTP. |
| `SECURITY_COOKIE_NAME` / `SECURE` / `SAME_SITE` / `PATH` | Cookie `rdam_rt` (`HttpOnly`, `SameSite=Strict`, `SECURE=true` en producción HTTPS). |
| `STP_EMULACION_ENABLED` | `false` en producción con `prod_rdam.pem` montado `:ro`. |
| `CORS_ALLOWED_ORIGINS` | Lista blanca estricta de orígenes web permitidos (incluye `https://multiplicando.lksbaas.com` y `http://multiplicando.lksbaas.com` por defecto). |

- **Contenedor (`Dockerfile`):** multi-stage (`maven:3.9-eclipse-temurin-17` -> `amazoncorretto:17-alpine3.21`), usuario **`10001:10001`**, `EXPOSE 9080`, `HEALTHCHECK` en `/api/v2/health`.
- **Despliegue standalone (`multiplicando.lksbaas.com`):** publicado únicamente en loopback `127.0.0.1:9084:9080` y conectado al frontend (`rdam-frontend`, puerto `9083:8080`) mediante la red Docker `rdam-net`.

```bash
# Suite de pruebas unitarias e integración H2 (132 pruebas)
mvn test

# Red compartida y empaquetado standalone
docker network create rdam-net
docker build -t rdam/ms-onboarding:v2 .

# Ejecución standalone en 127.0.0.1:9084 -> 9080 interno
docker run -d --name rdam-backend --network rdam-net --restart unless-stopped \
  -p 127.0.0.1:9084:9080 \
  -e CORS_ALLOWED_ORIGINS="https://multiplicando.lksbaas.com,http://multiplicando.lksbaas.com" \
  -e SECURITY_COOKIE_SECURE="true" \
  rdam/ms-onboarding:v2

# Auditoría secuencial Trivy
trivy config --severity MEDIUM,HIGH,CRITICAL .
trivy image -q --scanners vuln,secret,misconfig --severity HIGH,CRITICAL rdam/ms-onboarding:v2
```
