-- =============================================================================
-- Esquema DDL v2 - Seguridad MFA (Google Authenticator TOTP), Sesiones y Contraseñas
-- Alcance ORM: únicamente esquemas onboarding y seguridad (tesorería queda fuera)
-- =============================================================================

CREATE SCHEMA IF NOT EXISTS seguridad;

-- 1. Columnas aditivas en onboarding.prospecto para migración transparente a BCrypt
ALTER TABLE onboarding.prospecto
    ADD COLUMN IF NOT EXISTS contrasena_hash VARCHAR(255);

ALTER TABLE onboarding.prospecto
    ADD COLUMN IF NOT EXISTS contrasena_algoritmo VARCHAR(30) NOT NULL DEFAULT 'AES_LEGACY';

ALTER TABLE onboarding.prospecto
    ADD COLUMN IF NOT EXISTS requiere_cambio_contrasena BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE onboarding.prospecto
    ADD COLUMN IF NOT EXISTS fecha_cambio_contrasena TIMESTAMP WITHOUT TIME ZONE;

-- 2. Secreto TOTP (Google Authenticator) por prospecto y cliente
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

CREATE INDEX IF NOT EXISTS idx_usuario_mfa_totp_cliente
    ON seguridad.usuario_mfa_totp(numero_cliente);

-- 3. Challenges temporales para enrolamiento (correo previo + activación TOTP) y login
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

CREATE INDEX IF NOT EXISTS idx_challenge_mfa_prospecto_est
    ON seguridad.challenge_mfa(prospecto_id, proposito, estado);

-- 4. Sesiones activas (1 sesión por dispositivo/pestaña + rotación de Refresh Token)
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

CREATE INDEX IF NOT EXISTS idx_sesion_usuario_prospecto_est
    ON seguridad.sesion_usuario(prospecto_id, estado);

-- 5. Autorizaciones TOTP atómicas ligadas a (prospecto, numero_cliente, sesion, operacion, payload)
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

CREATE INDEX IF NOT EXISTS idx_autorizacion_op_busqueda
    ON seguridad.autorizacion_operacion(token_autorizacion, prospecto_id, session_id, usada);

-- 6. Bitácora persistente de trazabilidad técnica, sesiones, MFA, rate limit y errores internos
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

CREATE INDEX IF NOT EXISTS idx_bitacora_trazabilidad_fecha
    ON seguridad.bitacora_trazabilidad(fecha_evento DESC);

CREATE INDEX IF NOT EXISTS idx_bitacora_trazabilidad_usr_fecha
    ON seguridad.bitacora_trazabilidad(identificador_usuario, fecha_evento DESC);

CREATE INDEX IF NOT EXISTS idx_bitacora_trazabilidad_cat_fecha
    ON seguridad.bitacora_trazabilidad(categoria, fecha_evento DESC);

-- 7. Matriz antifraude y límites configurables por cliente (individual y dispersión masiva)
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

-- 8. Registro histórico diario para cálculo de topes antifraude y detección de duplicados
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

CREATE INDEX IF NOT EXISTS idx_antifraude_cliente_dia
    ON seguridad.registro_operacion_antifraude(numero_cliente, tipo_flujo, fecha_operacion);

CREATE INDEX IF NOT EXISTS idx_antifraude_duplicado
    ON seguridad.registro_operacion_antifraude(numero_cliente, huella_duplicado, fecha_registro DESC);
