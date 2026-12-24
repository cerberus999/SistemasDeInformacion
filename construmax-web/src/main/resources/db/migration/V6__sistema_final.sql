-- =====================================================================
-- V6: versión final. Usuarios/roles, sesiones, bitácora, datos completos de
-- proveedor, alertas con ciclo de vida, conteos con autorización y
-- solicitudes de reposición. Todas las columnas nuevas son opcionales: no se
-- inventan valores para los datos existentes.
-- =====================================================================

CREATE TABLE usuario (
    id            SERIAL       PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL,
    nombre        VARCHAR(100) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    rol           VARCHAR(20)  NOT NULL,
    activo        BOOLEAN      NOT NULL DEFAULT TRUE,
    creado        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_usuario_username UNIQUE (username),
    CONSTRAINT chk_usuario_rol CHECK (rol IN ('ADMIN','SUPERVISOR','COMPRAS','ALMACEN','CONSULTA'))
);

CREATE TABLE sesion (
    token_hash CHAR(64)    PRIMARY KEY,
    id_usuario INT         NOT NULL REFERENCES usuario(id) ON DELETE CASCADE,
    creada     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expira     TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_sesion_usuario ON sesion(id_usuario);

CREATE TABLE bitacora (
    id         BIGSERIAL    PRIMARY KEY,
    fecha      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    usuario    VARCHAR(100) NOT NULL,
    accion     VARCHAR(60)  NOT NULL,
    entidad    VARCHAR(40),
    entidad_id VARCHAR(80),
    detalle    TEXT
);
CREATE INDEX idx_bitacora_fecha ON bitacora(fecha DESC);

-- Productos
ALTER TABLE producto ADD COLUMN descripcion VARCHAR(500);
ALTER TABLE producto ADD COLUMN creado TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- Proveedores: datos comerciales y de suministro (todos opcionales; se detecta lo que falta)
ALTER TABLE proveedor ADD COLUMN documento_fiscal       VARCHAR(30);
ALTER TABLE proveedor ADD COLUMN telefono               VARCHAR(30);
ALTER TABLE proveedor ADD COLUMN email                  VARCHAR(120);
ALTER TABLE proveedor ADD COLUMN direccion              VARCHAR(200);
ALTER TABLE proveedor ADD COLUMN condiciones_pago       VARCHAR(200);
ALTER TABLE proveedor ADD COLUMN condiciones_suministro VARCHAR(300);

ALTER TABLE producto_proveedor ADD COLUMN cantidad_minima NUMERIC(12,3);
ALTER TABLE producto_proveedor ADD COLUMN observaciones   VARCHAR(300);

-- Relación producto-proveedor deducida de las órdenes de compra existentes
-- (sin precio ni plazo: esos datos no constan y deben cargarse).
INSERT INTO producto_proveedor (id_producto, id_proveedor)
SELECT DISTINCT l.sku, o.id_proveedor
FROM linea_orden l JOIN orden_compra o ON o.id = l.id_orden
ON CONFLICT DO NOTHING;

-- Movimientos
ALTER TABLE movimiento_inventario ADD COLUMN usuario     VARCHAR(100);
ALTER TABLE movimiento_inventario ADD COLUMN observacion VARCHAR(300);

-- Alertas: PENDIENTE -> ENVIADA -> ATENDIDA
ALTER TABLE alerta DROP CONSTRAINT chk_alerta_estado;
UPDATE alerta SET estado = 'ATENDIDA'  WHERE estado = 'CERRADA';
UPDATE alerta SET estado = 'PENDIENTE' WHERE estado = 'REABIERTA';
ALTER TABLE alerta ADD CONSTRAINT chk_alerta_estado CHECK (estado IN ('PENDIENTE','ENVIADA','ATENDIDA'));
ALTER TABLE alerta ADD COLUMN saldo           NUMERIC(12,3);
ALTER TABLE alerta ADD COLUMN punto_pedido    NUMERIC(12,3);
ALTER TABLE alerta ADD COLUMN fecha_envio     TIMESTAMPTZ;
ALTER TABLE alerta ADD COLUMN fecha_atencion  TIMESTAMPTZ;
ALTER TABLE alerta ADD COLUMN atendida_por    VARCHAR(100);
ALTER TABLE alerta ADD COLUMN nota            VARCHAR(300);
CREATE UNIQUE INDEX uq_alerta_abierta ON alerta(sku, almacen_id) WHERE estado IN ('PENDIENTE','ENVIADA');

-- Conteos físicos: el ajuste requiere autorización
ALTER TABLE conteo_fisico DROP CONSTRAINT chk_conteo_estado;
ALTER TABLE conteo_fisico ADD CONSTRAINT chk_conteo_estado CHECK (estado IN ('PENDIENTE','APROBADO','RECHAZADO','SIN_DIFERENCIA'));
ALTER TABLE conteo_fisico ADD COLUMN saldo_sistema    NUMERIC(12,3);
ALTER TABLE conteo_fisico ADD COLUMN observacion      VARCHAR(300);
ALTER TABLE conteo_fisico ADD COLUMN usuario          VARCHAR(100);
ALTER TABLE conteo_fisico ADD COLUMN resuelto_por     VARCHAR(100);
ALTER TABLE conteo_fisico ADD COLUMN fecha_resolucion TIMESTAMPTZ;
ALTER TABLE conteo_fisico ADD COLUMN nota_resolucion  VARCHAR(300);

-- Solicitudes de reposición (se mantienen en revisión mientras falten datos críticos)
CREATE TABLE solicitud_reposicion (
    id                 BIGSERIAL    PRIMARY KEY,
    sku                VARCHAR(20)  NOT NULL REFERENCES producto(sku),
    almacen_id         VARCHAR(40)  NOT NULL REFERENCES almacen(id),
    id_proveedor       INT          REFERENCES proveedor(id),
    cantidad           NUMERIC(12,3),
    cantidad_sugerida  NUMERIC(12,3),
    estado             VARCHAR(20)  NOT NULL DEFAULT 'EN_REVISION',
    nota               VARCHAR(300),
    creada_por         VARCHAR(100) NOT NULL,
    fecha              TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    confirmada_por     VARCHAR(100),
    fecha_confirmacion TIMESTAMPTZ,
    id_orden           VARCHAR(40)  REFERENCES orden_compra(id),
    CONSTRAINT chk_solicitud_estado CHECK (estado IN ('EN_REVISION','LISTA','CONFIRMADA','CANCELADA')),
    CONSTRAINT chk_solicitud_cantidad CHECK (cantidad IS NULL OR cantidad > 0)
);
CREATE UNIQUE INDEX uq_solicitud_abierta ON solicitud_reposicion(sku, almacen_id) WHERE estado IN ('EN_REVISION','LISTA');
