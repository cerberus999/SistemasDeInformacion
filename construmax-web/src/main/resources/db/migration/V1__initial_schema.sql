-- ============================================================
--  V1__initial_schema.sql
--  CONSTRUMAX – Esquema inicial (PostgreSQL)
--  Referencia: Dossier A4, sección 4.2 (Modelo de datos)
--              Tablas, constraints, índices y comentarios
--              reflejan el modelo E-R de Recepción y Reposición.
-- ============================================================

-- ------------------------------------------------------------
-- 1. CATEGORÍA
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS categoria (
    id          SERIAL       PRIMARY KEY,
    nombre      VARCHAR(100) NOT NULL,
    descripcion TEXT,
    CONSTRAINT uq_categoria_nombre UNIQUE (nombre)
);

COMMENT ON TABLE  categoria          IS 'Clasificación de productos (A4 §4.2.1)';
COMMENT ON COLUMN categoria.nombre  IS 'Nombre único de la categoría';

-- ------------------------------------------------------------
-- 2. UNIDAD DE MEDIDA
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS unidad_medida (
    id           SERIAL      PRIMARY KEY,
    nombre       VARCHAR(50) NOT NULL,
    abreviatura  VARCHAR(10) NOT NULL,
    CONSTRAINT uq_unidad_nombre UNIQUE (nombre)
);

COMMENT ON TABLE unidad_medida IS 'Unidades de medida usadas en movimientos (A4 §4.2.1)';

-- ------------------------------------------------------------
-- 3. PRODUCTO
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS producto (
    sku           VARCHAR(20)    PRIMARY KEY,
    nombre        VARCHAR(150)   NOT NULL,
    id_categoria  INT            REFERENCES categoria(id)     ON DELETE RESTRICT,
    id_unidad     INT            REFERENCES unidad_medida(id) ON DELETE RESTRICT,
    punto_pedido  NUMERIC(12,3)  NOT NULL DEFAULT 0,
    estado        VARCHAR(20)    NOT NULL DEFAULT 'ACTIVO',
    CONSTRAINT chk_producto_estado CHECK (estado IN ('ACTIVO','INACTIVO'))
);

CREATE INDEX IF NOT EXISTS idx_producto_categoria ON producto(id_categoria);
CREATE INDEX IF NOT EXISTS idx_producto_estado    ON producto(estado);

COMMENT ON TABLE  producto              IS 'Artículo de inventario (A4 §4.2.1 – RF-01)';
COMMENT ON COLUMN producto.punto_pedido IS 'Nivel de existencia que dispara alerta de reposición (RN-05)';

-- ------------------------------------------------------------
-- 4. PROVEEDOR
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS proveedor (
    id            SERIAL       PRIMARY KEY,
    razon_social  VARCHAR(200) NOT NULL,
    contacto      VARCHAR(100),
    estado        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVO',
    CONSTRAINT chk_proveedor_estado CHECK (estado IN ('ACTIVO','INACTIVO'))
);

COMMENT ON TABLE proveedor IS 'Proveedor habilitado (A4 §4.2.2)';

-- ------------------------------------------------------------
-- 5. PRODUCTO – PROVEEDOR  (relación N:N con atributos)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS producto_proveedor (
    id_producto      VARCHAR(20)   NOT NULL REFERENCES producto(sku)     ON DELETE CASCADE,
    id_proveedor     INT           NOT NULL REFERENCES proveedor(id)      ON DELETE CASCADE,
    precio_unitario  NUMERIC(12,2),
    plazo_dias       INT,
    PRIMARY KEY (id_producto, id_proveedor)
);

COMMENT ON TABLE producto_proveedor IS 'Catálogo de precios y plazos por proveedor (A4 §4.2.2)';

-- ------------------------------------------------------------
-- 6. ORDEN DE COMPRA
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS orden_compra (
    id           VARCHAR(40) PRIMARY KEY,
    id_proveedor INT         NOT NULL REFERENCES proveedor(id) ON DELETE RESTRICT,
    fecha        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    estado       VARCHAR(20) NOT NULL DEFAULT 'APROBADA',
    CONSTRAINT chk_orden_estado CHECK (estado IN ('BORRADOR','APROBADA','RECIBIDA','CERRADA','ANULADA'))
);

CREATE INDEX IF NOT EXISTS idx_orden_proveedor ON orden_compra(id_proveedor);
CREATE INDEX IF NOT EXISTS idx_orden_estado    ON orden_compra(estado);

COMMENT ON TABLE orden_compra IS 'Cabecera de orden de compra emitida al proveedor (A4 §4.2.3 – RF-04)';

-- ------------------------------------------------------------
-- 7. LÍNEA DE ORDEN DE COMPRA
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS linea_orden (
    id_orden       VARCHAR(40)   NOT NULL REFERENCES orden_compra(id) ON DELETE CASCADE,
    nro_linea      INT           NOT NULL,
    sku            VARCHAR(20)   NOT NULL REFERENCES producto(sku)    ON DELETE RESTRICT,
    cantidad_pedida NUMERIC(12,3) NOT NULL,
    recibida_acum  NUMERIC(12,3) NOT NULL DEFAULT 0,
    PRIMARY KEY (id_orden, nro_linea),
    CONSTRAINT chk_linea_cantidad     CHECK (cantidad_pedida > 0),
    CONSTRAINT chk_linea_recibida     CHECK (recibida_acum  >= 0),
    CONSTRAINT chk_linea_no_excede    CHECK (recibida_acum  <= cantidad_pedida)
);

CREATE INDEX IF NOT EXISTS idx_linea_orden_sku ON linea_orden(sku);

COMMENT ON TABLE  linea_orden              IS 'Ítem de orden de compra (A4 §4.2.3 – RN-02)';
COMMENT ON COLUMN linea_orden.recibida_acum IS 'Acumulado de cantidad ya recibida; se incrementa en cada recepción parcial';

-- ------------------------------------------------------------
-- 8. RECEPCIÓN  (cabecera)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS recepcion (
    id                  VARCHAR(40) PRIMARY KEY,
    referencia_externa  VARCHAR(40) NOT NULL,
    id_orden            VARCHAR(40) REFERENCES orden_compra(id) ON DELETE RESTRICT,
    fecha               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    usuario             VARCHAR(100) NOT NULL,
    estado              VARCHAR(20)  NOT NULL DEFAULT 'CONFIRMADA',
    CONSTRAINT uq_recepcion_referencia UNIQUE (referencia_externa),
    CONSTRAINT chk_recepcion_estado CHECK (estado IN ('BORRADOR','CONFIRMADA','ANULADA'))
);

CREATE INDEX IF NOT EXISTS idx_recepcion_orden   ON recepcion(id_orden);
CREATE INDEX IF NOT EXISTS idx_recepcion_fecha   ON recepcion(fecha);

COMMENT ON TABLE  recepcion                   IS 'Acuse de recibo físico de mercadería (A4 §4.2.4 – RF-05)';
COMMENT ON COLUMN recepcion.referencia_externa IS 'Número de remito/albarán del proveedor; clave de idempotencia externa (RN-01)';

-- ------------------------------------------------------------
-- 9. LÍNEA DE RECEPCIÓN
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS linea_recepcion (
    id_recepcion      VARCHAR(40)   NOT NULL REFERENCES recepcion(id) ON DELETE CASCADE,
    nro_det           INT           NOT NULL,
    id_orden          VARCHAR(40),
    nro_linea         INT,
    sku               VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    cantidad_recibida NUMERIC(12,3) NOT NULL,
    unidad            VARCHAR(50),
    PRIMARY KEY (id_recepcion, nro_det),
    CONSTRAINT chk_linea_rec_cantidad CHECK (cantidad_recibida > 0),
    CONSTRAINT fk_linea_rec_orden FOREIGN KEY (id_orden, nro_linea)
        REFERENCES linea_orden(id_orden, nro_linea) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_linea_rec_sku ON linea_recepcion(sku);

COMMENT ON TABLE linea_recepcion IS 'Detalle de artículos recibidos en cada recepción (A4 §4.2.4 – RF-05)';

-- ------------------------------------------------------------
-- 10. MOVIMIENTO DE INVENTARIO
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS movimiento_inventario (
    id               BIGSERIAL       PRIMARY KEY,
    sku              VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    almacen_id       VARCHAR(40)   NOT NULL DEFAULT 'Central',
    tipo             VARCHAR(12)   NOT NULL,
    cantidad         NUMERIC(12,3) NOT NULL,
    origen           VARCHAR(100),
    idempotency_key  VARCHAR(64)   NOT NULL,
    fecha            TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_movimiento_idempotency UNIQUE (idempotency_key),
    CONSTRAINT chk_movimiento_tipo CHECK (tipo IN ('APERTURA','ENTRADA','SALIDA','AJUSTE')),
    CONSTRAINT chk_movimiento_cantidad CHECK (cantidad <> 0)
);

CREATE INDEX IF NOT EXISTS idx_mov_sku_almacen ON movimiento_inventario(sku, almacen_id);
CREATE INDEX IF NOT EXISTS idx_mov_fecha       ON movimiento_inventario(fecha);

COMMENT ON TABLE  movimiento_inventario                 IS 'Libro mayor de inventario; fuente de verdad para saldos (A4 §4.2.5 – RF-06)';
COMMENT ON COLUMN movimiento_inventario.idempotency_key IS 'Clave única que previene doble registro; formato: referencia_externa:nro_linea (RN-01)';

-- ------------------------------------------------------------
-- 11. EXISTENCIA  (saldo proyectado por almacén)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS existencia (
    sku           VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    almacen_id    VARCHAR(40)   NOT NULL DEFAULT 'Central',
    fisico        NUMERIC(12,3) NOT NULL DEFAULT 0,
    comprometidos NUMERIC(12,3) NOT NULL DEFAULT 0,
    PRIMARY KEY (sku, almacen_id),
    CONSTRAINT chk_existencia_fisico        CHECK (fisico        >= 0),
    CONSTRAINT chk_existencia_comprometidos CHECK (comprometidos >= 0)
);

COMMENT ON TABLE  existencia              IS 'Saldo de inventario por almacén (A4 §4.2.5 – RF-07)';
COMMENT ON COLUMN existencia.fisico       IS 'Cantidad física confirmada; se actualiza en cada recepción';
COMMENT ON COLUMN existencia.comprometidos IS 'Cantidad reservada por órdenes de venta pendientes';

-- ------------------------------------------------------------
-- 12. CONTEO FÍSICO
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS conteo_fisico (
    id          BIGSERIAL       PRIMARY KEY,
    sku         VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    almacen_id  VARCHAR(40)   NOT NULL,
    contado     NUMERIC(12,3) NOT NULL,
    diferencia  NUMERIC(12,3),
    estado      VARCHAR(20)   NOT NULL DEFAULT 'PENDIENTE',
    fecha       TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_conteo_estado CHECK (estado IN ('PENDIENTE','APROBADO','RECHAZADO'))
);

CREATE INDEX IF NOT EXISTS idx_conteo_sku    ON conteo_fisico(sku);
CREATE INDEX IF NOT EXISTS idx_conteo_estado ON conteo_fisico(estado);

COMMENT ON TABLE conteo_fisico IS 'Registro de inventarios cíclicos (A4 §4.2.6 – RF-08)';

-- ------------------------------------------------------------
-- 13. ALERTA
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS alerta (
    id           BIGSERIAL       PRIMARY KEY,
    sku          VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    almacen_id   VARCHAR(40)   NOT NULL,
    motivo       TEXT,
    estado       VARCHAR(20)   NOT NULL DEFAULT 'PENDIENTE',
    fecha        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    destinatario VARCHAR(100),
    CONSTRAINT chk_alerta_estado CHECK (estado IN ('PENDIENTE','ATENDIDA','CERRADA','REABIERTA'))
);

CREATE INDEX IF NOT EXISTS idx_alerta_sku    ON alerta(sku);
CREATE INDEX IF NOT EXISTS idx_alerta_estado ON alerta(estado);

COMMENT ON TABLE alerta IS 'Notificaciones de punto de pedido y anomalías de stock (A4 §4.2.7 – RF-09, RN-05)';

-- ------------------------------------------------------------
-- 14. PARÁMETRO DE REPOSICIÓN
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS parametro_reposicion (
    id               BIGSERIAL       PRIMARY KEY,
    sku              VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    demanda_diaria   NUMERIC(12,3),
    lead_time_dias   INT,
    stock_seguridad  NUMERIC(12,3),
    revision_dias    INT,
    minimo           NUMERIC(12,3),
    multiplo         NUMERIC(12,3),
    vigente_desde    DATE          NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_param_sku ON parametro_reposicion(sku);

COMMENT ON TABLE parametro_reposicion IS 'Parámetros del modelo de reposición (A4 §4.2.8 – RF-10, RN-06)';

-- ------------------------------------------------------------
-- 15. SUGERENCIA DE REPOSICIÓN
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sugerencia_reposicion (
    id                BIGSERIAL       PRIMARY KEY,
    sku               VARCHAR(20)   NOT NULL REFERENCES producto(sku) ON DELETE RESTRICT,
    punto_pedido      NUMERIC(12,3),
    stock_minimo      NUMERIC(12,3),
    stock_maximo      NUMERIC(12,3),
    brecha            NUMERIC(12,3),
    cantidad_sugerida NUMERIC(12,3),
    corte             TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_sug_sku   ON sugerencia_reposicion(sku);
CREATE INDEX IF NOT EXISTS idx_sug_corte ON sugerencia_reposicion(corte);

COMMENT ON TABLE sugerencia_reposicion IS 'Resultado del cálculo de cantidad a reponer (A4 §4.2.8 – RF-11)';
