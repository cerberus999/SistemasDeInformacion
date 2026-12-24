-- =====================================================================
-- V7: alinea el esquema físico con el diseño del A4.
--   §3.5 Fig. 14 y 15 (modelo relacional de recepción, inventario y reposición)
--   §3.6 nombres de claves (id_proveedor, id_orden, id_recepcion, ...)
--   §3.7 integridad referencial RESTRICT, índices, diccionario de datos
--   §2.5 Fig. 7  máquina de estados de la alerta
--   §1.3 actores: Almacén, Compras, Administración, Ventas y Soporte
-- No se inventan datos: las columnas nuevas sin dato conocido quedan en NULL.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Nombres de claves primarias según el A4 (§3.6, Fig. 14 y 15)
-- ---------------------------------------------------------------------
ALTER TABLE categoria             RENAME COLUMN id TO id_categoria;
ALTER TABLE unidad_medida         RENAME COLUMN id TO id_unidad;
ALTER TABLE proveedor             RENAME COLUMN id TO id_proveedor;
ALTER TABLE orden_compra          RENAME COLUMN id TO id_orden;
ALTER TABLE recepcion             RENAME COLUMN id TO id_recepcion;
ALTER TABLE movimiento_inventario RENAME COLUMN id TO id_movimiento;
ALTER TABLE alerta                RENAME COLUMN id TO id_alerta;
ALTER TABLE conteo_fisico         RENAME COLUMN id TO id_conteo;

-- ---------------------------------------------------------------------
-- 2. Integridad referencial: ON DELETE RESTRICT y ON UPDATE RESTRICT en todas
--    las claves foráneas (§3.7). Impide borrar historial o alterar un SKU usado.
-- ---------------------------------------------------------------------
DO $$
DECLARE r RECORD; def TEXT;
BEGIN
    FOR r IN SELECT conname, conrelid::regclass AS tabla, pg_get_constraintdef(oid) AS d
             FROM pg_constraint WHERE contype = 'f' AND connamespace = 'public'::regnamespace
    LOOP
        def := regexp_replace(r.d, ' ON (DELETE|UPDATE) (CASCADE|RESTRICT|SET NULL|SET DEFAULT|NO ACTION)', '', 'g');
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', r.tabla, r.conname);
        EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I %s ON UPDATE RESTRICT ON DELETE RESTRICT', r.tabla, r.conname, def);
    END LOOP;
END $$;

-- ---------------------------------------------------------------------
-- 3. Orden de compra y línea (Fig. 14): id_externo UQ, precio pactado,
--    almacén de destino y fecha de entrega prevista (P de §5.2: corte + L).
-- ---------------------------------------------------------------------
ALTER TABLE orden_compra ADD COLUMN id_externo VARCHAR(40);
ALTER TABLE orden_compra ADD CONSTRAINT uq_orden_id_externo UNIQUE (id_externo);
ALTER TABLE orden_compra ADD COLUMN almacen_id VARCHAR(40) NOT NULL DEFAULT 'Central';
ALTER TABLE orden_compra ADD CONSTRAINT fk_orden_almacen FOREIGN KEY (almacen_id) REFERENCES almacen(id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE orden_compra ADD COLUMN fecha_entrega_prevista DATE;
COMMENT ON COLUMN orden_compra.fecha_entrega_prevista IS
    'Entrega comprometida por el proveedor. Solo cuenta como entrada elegible si es <= corte + L (A4 §5.2). NULL = no consta.';

ALTER TABLE linea_orden ADD COLUMN precio_pactado NUMERIC(12,2);
ALTER TABLE linea_orden ADD CONSTRAINT chk_linea_precio CHECK (precio_pactado IS NULL OR precio_pactado > 0);

-- Entradas pendientes (Fig. 15). El pendiente no se almacena (§3.5): se expone como vista.
CREATE VIEW entrada_pendiente AS
SELECT l.id_orden || ':' || l.nro_linea           AS id_entrada,
       l.id_orden, l.nro_linea, l.sku, o.almacen_id,
       l.cantidad_pedida - l.recibida_acum        AS cantidad_pendiente,
       o.fecha_entrega_prevista,
       (o.estado = 'APROBADA' AND l.cantidad_pedida > l.recibida_acum) AS elegible
FROM linea_orden l JOIN orden_compra o ON o.id_orden = l.id_orden;

-- ---------------------------------------------------------------------
-- 4. Existencia (Fig. 15 y Fig. 8): umbral crítico y corte del saldo.
-- ---------------------------------------------------------------------
ALTER TABLE existencia ADD COLUMN umbral_critico NUMERIC(12,3);
ALTER TABLE existencia ADD CONSTRAINT chk_existencia_umbral CHECK (umbral_critico IS NULL OR umbral_critico >= 0);
ALTER TABLE existencia ADD COLUMN corte TIMESTAMPTZ NOT NULL DEFAULT NOW();
COMMENT ON COLUMN existencia.umbral_critico IS 'Disponible que escala a alerta crítica (A4 §5.1). Valor sintético pendiente de validar por Administración.';
COMMENT ON COLUMN existencia.corte IS 'Momento del último cambio del saldo (instantánea al corte, Fig. 8).';

CREATE FUNCTION fn_existencia_corte() RETURNS trigger AS $$
BEGIN
    IF NEW.fisico IS DISTINCT FROM OLD.fisico OR NEW.comprometidos IS DISTINCT FROM OLD.comprometidos THEN
        NEW.corte := NOW();
    END IF;
    RETURN NEW;
END $$ LANGUAGE plpgsql;
CREATE TRIGGER trg_existencia_corte BEFORE UPDATE ON existencia FOR EACH ROW EXECUTE FUNCTION fn_existencia_corte();

-- Umbral crítico sintético del caso P003/Central (A4 §5.2: umbral_critico = 10).
UPDATE existencia SET umbral_critico = 10 WHERE sku = 'P003' AND almacen_id = 'Central';

-- ---------------------------------------------------------------------
-- 5. Parámetros de reposición versionados por producto, almacén y fecha
--    (Fig. 15: PK sku + almacen + desde).
-- ---------------------------------------------------------------------
ALTER TABLE parametro_reposicion ADD COLUMN almacen_id VARCHAR(40) NOT NULL DEFAULT 'Central';
ALTER TABLE parametro_reposicion ADD CONSTRAINT fk_parametro_almacen FOREIGN KEY (almacen_id) REFERENCES almacen(id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE parametro_reposicion DROP CONSTRAINT parametro_reposicion_pkey;
ALTER TABLE parametro_reposicion DROP COLUMN id;
ALTER TABLE parametro_reposicion ADD CONSTRAINT parametro_reposicion_pkey PRIMARY KEY (sku, almacen_id, vigente_desde);
ALTER TABLE parametro_reposicion ALTER COLUMN almacen_id DROP DEFAULT;

-- ---------------------------------------------------------------------
-- 6. Movimiento de inventario (Fig. 14): origen_ref y vínculo 1 - 0..1 con
--    la línea de recepción que lo originó.
-- ---------------------------------------------------------------------
ALTER TABLE movimiento_inventario RENAME COLUMN origen TO origen_ref;
ALTER TABLE movimiento_inventario ADD COLUMN id_recepcion VARCHAR(40);
ALTER TABLE movimiento_inventario ADD COLUMN nro_det INT;
ALTER TABLE movimiento_inventario ADD CONSTRAINT fk_movimiento_linea_recepcion
    FOREIGN KEY (id_recepcion, nro_det) REFERENCES linea_recepcion(id_recepcion, nro_det)
    ON UPDATE RESTRICT ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE movimiento_inventario ADD CONSTRAINT uq_movimiento_linea_recepcion UNIQUE (id_recepcion, nro_det);
UPDATE movimiento_inventario m SET id_recepcion = r.id_recepcion, nro_det = split_part(m.idempotency_key, ':', 2)::int
FROM recepcion r
WHERE m.tipo = 'ENTRADA' AND m.origen_ref = r.id_recepcion
  AND m.idempotency_key = r.referencia_externa || ':' || split_part(m.idempotency_key, ':', 2)
  AND split_part(m.idempotency_key, ':', 2) ~ '^[0-9]+$';

-- Índices del diccionario (§3.7)
CREATE INDEX idx_mov_sku_fecha ON movimiento_inventario(sku, fecha);

-- ---------------------------------------------------------------------
-- 7. Alerta: máquina de estados de la Fig. 7.
--    Pendiente (detectada) -> Asignada (Compras) -> En atención -> Atendida -> Cerrada
--    Cerrada -> Reabierta (nueva señal) -> En atención (reasignar)
-- ---------------------------------------------------------------------
DROP INDEX uq_alerta_abierta;
ALTER TABLE alerta DROP CONSTRAINT chk_alerta_estado;
UPDATE alerta SET estado = 'ASIGNADA' WHERE estado = 'ENVIADA';
ALTER TABLE alerta ADD CONSTRAINT chk_alerta_estado
    CHECK (estado IN ('PENDIENTE','ASIGNADA','EN_ATENCION','ATENDIDA','CERRADA','REABIERTA'));
ALTER TABLE alerta RENAME COLUMN fecha_envio TO fecha_asignacion;
ALTER TABLE alerta RENAME COLUMN nota TO evidencia;
ALTER TABLE alerta ADD COLUMN fecha_inicio_atencion TIMESTAMPTZ;
ALTER TABLE alerta ADD COLUMN fecha_cierre          TIMESTAMPTZ;
ALTER TABLE alerta ADD COLUMN fecha_reapertura      TIMESTAMPTZ;
CREATE UNIQUE INDEX uq_alerta_activa ON alerta(sku, almacen_id) WHERE estado <> 'CERRADA';
CREATE INDEX idx_alerta_estado_sku ON alerta(estado, sku);
-- La alerta se refiere a un saldo real (Fig. 15: FK sku + almacén).
ALTER TABLE alerta ADD CONSTRAINT fk_alerta_existencia FOREIGN KEY (sku, almacen_id)
    REFERENCES existencia(sku, almacen_id) ON UPDATE RESTRICT ON DELETE RESTRICT;

-- ---------------------------------------------------------------------
-- 8. Conteo físico: diccionario §3.7 (saldo_registrado, diferencia NOT NULL).
-- ---------------------------------------------------------------------
ALTER TABLE conteo_fisico RENAME COLUMN saldo_sistema TO saldo_registrado;
UPDATE conteo_fisico c SET saldo_registrado = COALESCE(c.saldo_registrado, c.contado - COALESCE(c.diferencia, 0));
UPDATE conteo_fisico SET diferencia = contado - saldo_registrado WHERE diferencia IS NULL;
ALTER TABLE conteo_fisico ALTER COLUMN saldo_registrado SET NOT NULL;
ALTER TABLE conteo_fisico ALTER COLUMN diferencia SET NOT NULL;

-- ---------------------------------------------------------------------
-- 9. Sugerencia de reposición (Fig. 15): instantánea de cada decisión del motor.
--    La tabla anterior nunca recibió filas; se recrea con las columnas del A4.
-- ---------------------------------------------------------------------
DROP TABLE sugerencia_reposicion;
CREATE TABLE sugerencia_reposicion (
    id_sugerencia     BIGSERIAL     PRIMARY KEY,
    sku               VARCHAR(20)   NOT NULL,
    almacen_id        VARCHAR(40)   NOT NULL,
    id_alerta         BIGINT,
    posicion_p        NUMERIC(12,3),
    punto_s           NUMERIC(12,3),
    objetivo_s        NUMERIC(12,3),
    brecha            NUMERIC(12,3),
    cantidad_sugerida NUMERIC(12,3),
    unidad            VARCHAR(50),
    decision          VARCHAR(30)   NOT NULL,
    faltante          TEXT,
    corte             TIMESTAMPTZ   NOT NULL,
    snapshot_id       VARCHAR(100)  NOT NULL,
    con_overrides     BOOLEAN       NOT NULL DEFAULT FALSE,
    usuario           VARCHAR(100),
    registrada        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_sugerencia_producto FOREIGN KEY (sku) REFERENCES producto(sku) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_sugerencia_almacen  FOREIGN KEY (almacen_id) REFERENCES almacen(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_sugerencia_alerta   FOREIGN KEY (id_alerta) REFERENCES alerta(id_alerta) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT chk_sugerencia_decision CHECK (decision IN ('SUGERIR','SIN_SUGERENCIA','DATOS_INSUFICIENTES','DATO_INVALIDO')),
    CONSTRAINT chk_sugerencia_q CHECK (cantidad_sugerida IS NULL OR cantidad_sugerida > 0)
);
CREATE INDEX idx_sug_sku_almacen ON sugerencia_reposicion(sku, almacen_id);
CREATE INDEX idx_sug_corte       ON sugerencia_reposicion(corte);
COMMENT ON TABLE sugerencia_reposicion IS
    'Fotografía de cada decisión del motor (P, s, S, brecha, Q, corte y faltantes) para que Compras la verifique (A4 §3.6, Fig. 15).';

-- ---------------------------------------------------------------------
-- 10. Consulta del asistente (clase ConsultaAsistente del A3).
-- ---------------------------------------------------------------------
CREATE TABLE consulta_asistente (
    id_consulta BIGSERIAL    PRIMARY KEY,
    fecha       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    usuario     VARCHAR(100) NOT NULL,
    pregunta    VARCHAR(500) NOT NULL,
    intencion   VARCHAR(30)  NOT NULL,
    resultado   VARCHAR(20)  NOT NULL,
    sku         VARCHAR(20),
    almacen_id  VARCHAR(40),
    fuente      VARCHAR(200),
    corte       TIMESTAMPTZ  NOT NULL,
    respuesta   TEXT         NOT NULL,
    CONSTRAINT chk_consulta_resultado CHECK (resultado IN ('RESPUESTA','PEDIR_ACLARACION','DERIVAR','NEGAR'))
);
CREATE INDEX idx_consulta_fecha ON consulta_asistente(fecha DESC);

-- ---------------------------------------------------------------------
-- 11. Bitácora con estado anterior/nuevo y referencia documental (RC-01).
-- ---------------------------------------------------------------------
ALTER TABLE bitacora ADD COLUMN estado_anterior TEXT;
ALTER TABLE bitacora ADD COLUMN estado_nuevo    TEXT;
ALTER TABLE bitacora ADD COLUMN referencia      VARCHAR(80);

-- ---------------------------------------------------------------------
-- 12. Roles de los actores del A2/A4 (§1.3).
-- ---------------------------------------------------------------------
ALTER TABLE usuario DROP CONSTRAINT chk_usuario_rol;
UPDATE usuario SET rol = 'ADMINISTRACION' WHERE rol = 'SUPERVISOR';
UPDATE usuario SET rol = 'VENTAS'         WHERE rol = 'CONSULTA';
UPDATE usuario SET rol = 'SOPORTE'        WHERE rol = 'ADMIN';
ALTER TABLE usuario ADD CONSTRAINT chk_usuario_rol CHECK (rol IN ('ALMACEN','COMPRAS','ADMINISTRACION','VENTAS','SOPORTE'));

-- ---------------------------------------------------------------------
-- 13. Comentarios con la numeración de requisitos y reglas del A2.
-- ---------------------------------------------------------------------
COMMENT ON TABLE  producto              IS 'Artículo de inventario con código único (A2 RF-01, RN-01)';
COMMENT ON COLUMN producto.punto_pedido IS 'Saldo que, alcanzado a la baja, genera alerta para Compras (A2 RN-06, RF-12)';
COMMENT ON TABLE  categoria             IS 'Clasificación de productos (A2 RF-02)';
COMMENT ON TABLE  unidad_medida         IS 'Unidades de medida de los productos (A2 RF-02)';
COMMENT ON TABLE  proveedor             IS 'Proveedor con identificador, razón social, contacto y estado (A2 RF-03)';
COMMENT ON TABLE  producto_proveedor    IS 'Condiciones de compra por proveedor: precio y plazo (A2 RF-04)';
COMMENT ON TABLE  orden_compra          IS 'Orden de compra emitida al proveedor (P2; origen de la recepción A2 RF-05)';
COMMENT ON TABLE  linea_orden           IS 'Ítem de orden de compra; recibida_acum <= cantidad_pedida (A2 RN-02)';
COMMENT ON TABLE  recepcion             IS 'Recepción parcial o total vinculada a la orden (A2 RF-05, RN-02)';
COMMENT ON COLUMN recepcion.referencia_externa IS 'Referencia del comprobante; clave de idempotencia (A2 RF-07, RN-04)';
COMMENT ON TABLE  linea_recepcion       IS 'Detalle recibido por línea de orden (A2 RF-05)';
COMMENT ON TABLE  movimiento_inventario IS 'Libro de movimientos con producto, cantidad, tipo, fecha, usuario y referencia (A2 RF-08, RC-01)';
COMMENT ON COLUMN movimiento_inventario.idempotency_key IS 'Un mismo identificador no afecta el saldo dos veces (A2 RF-07, RN-04)';
COMMENT ON TABLE  existencia            IS 'Saldo registrado por producto y almacén (A2 RF-09)';
COMMENT ON TABLE  conteo_fisico         IS 'Conteo físico y diferencia en revisión hasta autorización (A2 RF-10, RF-11, RN-05)';
COMMENT ON TABLE  alerta                IS 'Alerta de punto de pedido con destinatario, fecha, motivo y estado (A2 RF-12, RF-13, RN-06; A4 Fig. 7)';
COMMENT ON TABLE  parametro_reposicion  IS 'Parámetros d, L, SS, R, mínimo y múltiplo por producto, almacén y vigencia (A2 RF-14, RF-15)';
COMMENT ON TABLE  consulta_asistente    IS 'Consultas al asistente con resultado, fuente y corte (A2 RF-16, RF-17, RN-07)';
