package com.lksbaas.mx.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Inicializador de base de datos para tablas y secuencias de control SPEI
 * Permite garantizar idempotencia y prevenir dispersiones masivas duplicadas.
 */
@Component
public class DatabaseInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseInitializer.class);

    private final JdbcTemplate jdbcTemplate;

    public DatabaseInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        try {
            log.info("Verificando / Inicializando tablas y secuencias de control SPEI...");

            jdbcTemplate.execute("""
                CREATE SCHEMA IF NOT EXISTS spei;

                CREATE TABLE IF NOT EXISTS spei.lote_dispersion (
                    id BIGSERIAL PRIMARY KEY,
                    idempotency_key VARCHAR(120) NOT NULL UNIQUE,
                    cve_cliente VARCHAR(50) NOT NULL,
                    total_ordenes INT NOT NULL,
                    monto_total NUMERIC(16,2) NOT NULL,
                    estatus VARCHAR(30) NOT NULL,
                    respuesta_json TEXT,
                    fecha_creacion TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW(),
                    fecha_actualizacion TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_lote_dispersion_key ON spei.lote_dispersion(idempotency_key);

                CREATE TABLE IF NOT EXISTS spei.control_bloqueo_dispersion (
                    id BIGSERIAL PRIMARY KEY,
                    cve_cliente VARCHAR(50) NOT NULL,
                    cuenta_ordenante VARCHAR(30),
                    idempotency_key VARCHAR(120),
                    total_ordenes INT,
                    monto_total NUMERIC(16,2),
                    fecha_solicitud TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW(),
                    estatus VARCHAR(30) DEFAULT 'INICIADO'
                );

                CREATE INDEX IF NOT EXISTS idx_bloqueo_disp_cliente_fecha ON spei.control_bloqueo_dispersion(cve_cliente, fecha_solicitud DESC);
                CREATE INDEX IF NOT EXISTS idx_bloqueo_disp_cuenta_fecha ON spei.control_bloqueo_dispersion(cuenta_ordenante, fecha_solicitud DESC);

                CREATE SEQUENCE IF NOT EXISTS spei.seq_clave_rastreo START WITH 1 INCREMENT BY 1;
            """);

            log.info("Tablas y secuencias de control SPEI inicializadas exitosamente.");
        } catch (Exception e) {
            log.warn("Aviso al inicializar tablas de control SPEI (podrían existir ya): {}", e.getMessage());
        }

        try {
            log.info("Verificando / Inicializando tablas del esquema seguridad...");

            jdbcTemplate.execute("""
                CREATE SCHEMA IF NOT EXISTS seguridad;

                CREATE TABLE IF NOT EXISTS seguridad.codigo_transaccion (
                    id BIGSERIAL PRIMARY KEY,
                    identificador_usuario VARCHAR(100) NOT NULL,
                    correo_destino VARCHAR(150) NOT NULL,
                    tipo_transaccion VARCHAR(50) NOT NULL,
                    codigo_hash VARCHAR(255) NOT NULL,
                    token_solicitud VARCHAR(120) NOT NULL UNIQUE,
                    token_autorizacion VARCHAR(120),
                    estado VARCHAR(30) NOT NULL DEFAULT 'PENDIENTE',
                    intentos_fallidos INT NOT NULL DEFAULT 0,
                    max_intentos INT NOT NULL DEFAULT 3,
                    fecha_creacion TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW(),
                    fecha_expiracion TIMESTAMP WITHOUT TIME ZONE NOT NULL,
                    fecha_consumo TIMESTAMP WITHOUT TIME ZONE
                );

                CREATE INDEX IF NOT EXISTS idx_codigo_usr_tipo_est ON seguridad.codigo_transaccion(identificador_usuario, tipo_transaccion, estado);
                CREATE INDEX IF NOT EXISTS idx_codigo_token_sol ON seguridad.codigo_transaccion(token_solicitud);
                CREATE INDEX IF NOT EXISTS idx_codigo_token_aut ON seguridad.codigo_transaccion(token_autorizacion);

                CREATE TABLE IF NOT EXISTS seguridad.bitacora_correos (
                    id BIGSERIAL PRIMARY KEY,
                    identificador_usuario VARCHAR(100),
                    correo_destino VARCHAR(150) NOT NULL,
                    remitente VARCHAR(150),
                    tipo_correo VARCHAR(50) NOT NULL,
                    asunto VARCHAR(200),
                    estado VARCHAR(30) NOT NULL,
                    intentos INT NOT NULL DEFAULT 1,
                    token_solicitud VARCHAR(120),
                    detalle_error TEXT,
                    es_entorno_prueba BOOLEAN NOT NULL DEFAULT FALSE,
                    fecha_envio TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_bitacora_correos_usuario_fecha ON seguridad.bitacora_correos(identificador_usuario, fecha_envio DESC);
                CREATE INDEX IF NOT EXISTS idx_bitacora_correos_tipo_fecha ON seguridad.bitacora_correos(tipo_correo, fecha_envio DESC);
                CREATE INDEX IF NOT EXISTS idx_bitacora_correos_destino_fecha ON seguridad.bitacora_correos(correo_destino, fecha_envio DESC);

                CREATE TABLE IF NOT EXISTS seguridad.dominios_correo_permitidos (
                    id BIGSERIAL PRIMARY KEY,
                    dominio VARCHAR(150) NOT NULL UNIQUE,
                    activo BOOLEAN NOT NULL DEFAULT TRUE,
                    descripcion VARCHAR(255),
                    fecha_creacion TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW(),
                    fecha_actualizacion TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_dominios_correo_activo ON seguridad.dominios_correo_permitidos(LOWER(dominio), activo);

                INSERT INTO seguridad.dominios_correo_permitidos (dominio, activo, descripcion) VALUES
                    ('gmail.com', TRUE, 'Proveedor público autorizado'),
                    ('hotmail.com', TRUE, 'Proveedor público autorizado'),
                    ('outlook.com', TRUE, 'Proveedor público autorizado'),
                    ('icloud.com', TRUE, 'Proveedor público autorizado'),
                    ('live.com.mx', TRUE, 'Proveedor público autorizado'),
                    ('gpoaguila.com', TRUE, 'Dominio institucional de cliente'),
                    ('grupoconcordia.com', TRUE, 'Dominio institucional de cliente'),
                    ('gruposervicop.com', TRUE, 'Dominio institucional de cliente'),
                    ('haroindustries.com', TRUE, 'Dominio institucional de cliente'),
                    ('invervag.mx', TRUE, 'Dominio institucional de cliente'),
                    ('pacific-fibers.com', TRUE, 'Dominio institucional de cliente'),
                    ('servicop.com', TRUE, 'Dominio institucional de cliente'),
                    ('tktmoneyexchangeinc.com', TRUE, 'Dominio institucional de cliente'),
                    ('htomail.com', FALSE, 'Desactivado por seguridad: posible error de escritura de hotmail.com'),
                    ('test.rs', FALSE, 'Desactivado por seguridad: dominio de prueba')
                ON CONFLICT (dominio) DO NOTHING;

                CREATE TABLE IF NOT EXISTS seguridad.control_acceso_usuario (
                    id BIGSERIAL PRIMARY KEY,
                    identificador_usuario VARCHAR(100) NOT NULL UNIQUE,
                    activo BOOLEAN NOT NULL DEFAULT TRUE,
                    intentos_fallidos INT NOT NULL DEFAULT 0,
                    motivo_bloqueo VARCHAR(255),
                    fecha_ultimo_intento TIMESTAMP WITHOUT TIME ZONE,
                    fecha_bloqueo TIMESTAMP WITHOUT TIME ZONE,
                    fecha_actualizacion TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_control_acceso_usr_activo ON seguridad.control_acceso_usuario(identificador_usuario, activo);

                CREATE TABLE IF NOT EXISTS seguridad.bitacora_accesos (
                    id BIGSERIAL PRIMARY KEY,
                    identificador_usuario VARCHAR(100),
                    correo_electronico VARCHAR(150),
                    evento VARCHAR(60) NOT NULL,
                    exitoso BOOLEAN NOT NULL DEFAULT FALSE,
                    intentos_fallidos INT,
                    detalle TEXT,
                    ip_origen VARCHAR(64),
                    user_agent VARCHAR(255),
                    fecha_evento TIMESTAMP WITHOUT TIME ZONE DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_bitacora_accesos_usr_fecha ON seguridad.bitacora_accesos(identificador_usuario, fecha_evento DESC);
                CREATE INDEX IF NOT EXISTS idx_bitacora_accesos_evento_fecha ON seguridad.bitacora_accesos(evento, fecha_evento DESC);

                CREATE TABLE IF NOT EXISTS seguridad.usuario_mfa_totp (
                    id BIGSERIAL PRIMARY KEY,
                    prospecto_id INTEGER NOT NULL UNIQUE,
                    numero_cliente VARCHAR(50),
                    secreto_cifrado VARCHAR(512) NOT NULL,
                    iv_gcm VARCHAR(64) NOT NULL,
                    version_llave VARCHAR(20) NOT NULL DEFAULT 'v1',
                    algoritmo VARCHAR(20) NOT NULL DEFAULT 'HmacSHA1',
                    digitos INTEGER NOT NULL DEFAULT 6,
                    periodo_segundos INTEGER NOT NULL DEFAULT 30,
                    totp_activo BOOLEAN NOT NULL DEFAULT FALSE,
                    enrolado_en TIMESTAMP WITHOUT TIME ZONE,
                    ultimo_paso_usado BIGINT,
                    intentos_fallidos INTEGER NOT NULL DEFAULT 0,
                    bloqueado_hasta TIMESTAMP WITHOUT TIME ZONE,
                    fecha_actualizacion TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_usuario_mfa_totp_cliente ON seguridad.usuario_mfa_totp(numero_cliente);

                CREATE TABLE IF NOT EXISTS seguridad.challenge_mfa (
                    challenge_id VARCHAR(64) PRIMARY KEY,
                    prospecto_id INTEGER NOT NULL,
                    numero_cliente VARCHAR(50),
                    proposito VARCHAR(40) NOT NULL,
                    token_correo_asociado VARCHAR(120),
                    estado VARCHAR(30) NOT NULL DEFAULT 'PENDIENTE',
                    intentos_fallidos INTEGER NOT NULL DEFAULT 0,
                    max_intentos INTEGER NOT NULL DEFAULT 3,
                    ip_origen VARCHAR(64),
                    user_agent VARCHAR(255),
                    expira_en TIMESTAMP WITHOUT TIME ZONE NOT NULL,
                    fecha_creacion TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_challenge_mfa_prospecto_est ON seguridad.challenge_mfa(prospecto_id, proposito, estado);

                CREATE TABLE IF NOT EXISTS seguridad.sesion_usuario (
                    session_id VARCHAR(64) PRIMARY KEY,
                    prospecto_id INTEGER NOT NULL,
                    numero_cliente VARCHAR(50),
                    numero_telefono VARCHAR(30) NOT NULL,
                    jti_actual VARCHAR(64) NOT NULL,
                    refresh_token_hash VARCHAR(128) NOT NULL UNIQUE,
                    tab_id_hash VARCHAR(128) NOT NULL,
                    ip_origen VARCHAR(64),
                    user_agent VARCHAR(255),
                    scope VARCHAR(40) NOT NULL DEFAULT 'FULL',
                    estado VARCHAR(30) NOT NULL DEFAULT 'ACTIVA',
                    expira_en TIMESTAMP WITHOUT TIME ZONE NOT NULL,
                    ultimo_uso_en TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW(),
                    fecha_creacion TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_sesion_usuario_prospecto_est ON seguridad.sesion_usuario(prospecto_id, estado);

                CREATE TABLE IF NOT EXISTS seguridad.autorizacion_operacion (
                    token_autorizacion VARCHAR(64) PRIMARY KEY,
                    prospecto_id INTEGER NOT NULL,
                    numero_cliente VARCHAR(50),
                    session_id VARCHAR(64) NOT NULL,
                    tipo_operacion VARCHAR(50) NOT NULL,
                    payload_hash VARCHAR(128) NOT NULL,
                    usada BOOLEAN NOT NULL DEFAULT FALSE,
                    usada_en TIMESTAMP WITHOUT TIME ZONE,
                    expira_en TIMESTAMP WITHOUT TIME ZONE NOT NULL,
                    fecha_creacion TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_autorizacion_op_busqueda ON seguridad.autorizacion_operacion(token_autorizacion, prospecto_id, session_id, usada);

                CREATE TABLE IF NOT EXISTS seguridad.bitacora_trazabilidad (
                    id BIGSERIAL PRIMARY KEY,
                    trace_id VARCHAR(64) NOT NULL,
                    nivel VARCHAR(16) NOT NULL,
                    categoria VARCHAR(40) NOT NULL,
                    evento VARCHAR(80) NOT NULL,
                    identificador_usuario VARCHAR(100),
                    numero_cliente VARCHAR(50),
                    session_id VARCHAR(64),
                    ruta VARCHAR(160),
                    metodo_http VARCHAR(10),
                    codigo_http INTEGER,
                    ip_origen VARCHAR(64),
                    user_agent VARCHAR(255),
                    mensaje VARCHAR(500),
                    detalle TEXT,
                    fecha_evento TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_bitacora_trazabilidad_fecha ON seguridad.bitacora_trazabilidad(fecha_evento DESC);
                CREATE INDEX IF NOT EXISTS idx_bitacora_trazabilidad_usr_fecha ON seguridad.bitacora_trazabilidad(identificador_usuario, fecha_evento DESC);
                CREATE INDEX IF NOT EXISTS idx_bitacora_trazabilidad_cat_fecha ON seguridad.bitacora_trazabilidad(categoria, fecha_evento DESC);

                CREATE TABLE IF NOT EXISTS seguridad.matriz_limites_cliente (
                    numero_cliente VARCHAR(50) PRIMARY KEY,
                    monto_max_operacion_individual NUMERIC(16,2) NOT NULL DEFAULT 500000.00,
                    monto_max_diario_individual NUMERIC(16,2) NOT NULL DEFAULT 2000000.00,
                    max_operaciones_dia_individual INTEGER NOT NULL DEFAULT 50,
                    ventana_duplicado_minutos INTEGER NOT NULL DEFAULT 5,
                    monto_max_lote_masivo NUMERIC(16,2) NOT NULL DEFAULT 5000000.00,
                    monto_max_diario_masivo NUMERIC(16,2) NOT NULL DEFAULT 15000000.00,
                    max_lotes_dia_masivo INTEGER NOT NULL DEFAULT 5,
                    max_ordenes_por_lote_masivo INTEGER NOT NULL DEFAULT 250,
                    bloquear_duplicados_en_lote BOOLEAN NOT NULL DEFAULT TRUE,
                    activo BOOLEAN NOT NULL DEFAULT TRUE,
                    fecha_actualizacion TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                INSERT INTO seguridad.matriz_limites_cliente (numero_cliente)
                VALUES ('DEFAULT')
                ON CONFLICT (numero_cliente) DO NOTHING;

                CREATE TABLE IF NOT EXISTS seguridad.registro_operacion_antifraude (
                    id BIGSERIAL PRIMARY KEY,
                    numero_cliente VARCHAR(50) NOT NULL,
                    tipo_flujo VARCHAR(20) NOT NULL,
                    cuenta_beneficiario VARCHAR(30),
                    monto NUMERIC(16,2) NOT NULL,
                    cantidad_ordenes INTEGER NOT NULL DEFAULT 1,
                    huella_duplicado VARCHAR(128),
                    estado VARCHAR(20) NOT NULL DEFAULT 'COMPLETADA',
                    fecha_operacion DATE NOT NULL DEFAULT CURRENT_DATE,
                    fecha_registro TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
                );

                CREATE INDEX IF NOT EXISTS idx_antifraude_cliente_dia ON seguridad.registro_operacion_antifraude(numero_cliente, tipo_flujo, fecha_operacion);
                CREATE INDEX IF NOT EXISTS idx_antifraude_duplicado ON seguridad.registro_operacion_antifraude(numero_cliente, huella_duplicado, fecha_registro DESC);
            """);

            log.info("Tablas del esquema seguridad inicializadas exitosamente.");
        } catch (Exception e) {
            log.warn("Aviso al inicializar tablas del esquema seguridad (podrían existir ya): {}", e.getMessage());
        }

        try {
            jdbcTemplate.execute("""
                ALTER TABLE onboarding.prospecto ADD COLUMN IF NOT EXISTS contrasena_hash VARCHAR(255);
                ALTER TABLE onboarding.prospecto ADD COLUMN IF NOT EXISTS contrasena_algoritmo VARCHAR(30) NOT NULL DEFAULT 'AES_LEGACY';
                ALTER TABLE onboarding.prospecto ADD COLUMN IF NOT EXISTS requiere_cambio_contrasena BOOLEAN NOT NULL DEFAULT FALSE;
                ALTER TABLE onboarding.prospecto ADD COLUMN IF NOT EXISTS fecha_cambio_contrasena TIMESTAMP WITHOUT TIME ZONE;
            """);
        } catch (Exception e) {
            log.warn("Aviso al verificar columnas v2 en onboarding.prospecto: {}", e.getMessage());
        }
    }
}

