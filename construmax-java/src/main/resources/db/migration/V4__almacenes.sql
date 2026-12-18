-- =====================================================================
-- V4: catálogo de almacenes. Hasta V3, almacen_id era un texto libre
-- ('Central'). Ahora es una tabla con integridad referencial, y las
-- tablas que ya guardaban almacen_id pasan a referenciarla.
-- =====================================================================

CREATE TABLE IF NOT EXISTS almacen (
    id           VARCHAR(40)  PRIMARY KEY,
    descripcion  VARCHAR(150) NOT NULL,
    estado       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVO',
    CONSTRAINT chk_almacen_estado CHECK (estado IN ('ACTIVO','INACTIVO'))
);
COMMENT ON TABLE almacen IS 'Almacén o sucursal donde se guarda inventario (A4 §3.5, existencia por almacén)';

INSERT INTO almacen (id, descripcion, estado) VALUES
    ('Central', 'Almacén Central (casa matriz)', 'ACTIVO'),
    ('Norte',   'Sucursal Norte',                'ACTIVO'),
    ('Sur',     'Depósito Sur (cerrado)',        'INACTIVO')
ON CONFLICT (id) DO NOTHING;

-- Cualquier almacen_id previo que no esté en el catálogo se conserva (no se pierde historial).
INSERT INTO almacen (id, descripcion, estado)
SELECT DISTINCT a, a, 'ACTIVO'
FROM (SELECT almacen_id AS a FROM existencia
      UNION SELECT almacen_id FROM movimiento_inventario
      UNION SELECT almacen_id FROM conteo_fisico
      UNION SELECT almacen_id FROM alerta) t
ON CONFLICT (id) DO NOTHING;

ALTER TABLE existencia            ADD CONSTRAINT fk_existencia_almacen   FOREIGN KEY (almacen_id) REFERENCES almacen(id) ON DELETE RESTRICT;
ALTER TABLE movimiento_inventario ADD CONSTRAINT fk_movimiento_almacen   FOREIGN KEY (almacen_id) REFERENCES almacen(id) ON DELETE RESTRICT;
ALTER TABLE conteo_fisico         ADD CONSTRAINT fk_conteo_almacen       FOREIGN KEY (almacen_id) REFERENCES almacen(id) ON DELETE RESTRICT;
ALTER TABLE alerta                ADD CONSTRAINT fk_alerta_almacen       FOREIGN KEY (almacen_id) REFERENCES almacen(id) ON DELETE RESTRICT;

-- Stock de demostración en la sucursal Norte (libro y saldo coinciden).
-- P001 queda bajo su punto de pedido (5 <= 15) para mostrar la alerta.
INSERT INTO movimiento_inventario (sku, almacen_id, tipo, cantidad, origen, idempotency_key) VALUES
    ('P001', 'Norte', 'APERTURA',  5, 'A2-APERTURA', 'APERTURA:P001:Norte'),
    ('P002', 'Norte', 'APERTURA', 30, 'A2-APERTURA', 'APERTURA:P002:Norte')
ON CONFLICT (idempotency_key) DO NOTHING;

INSERT INTO existencia (sku, almacen_id, fisico, comprometidos) VALUES
    ('P001', 'Norte',  5, 0),
    ('P002', 'Norte', 30, 0)
ON CONFLICT (sku, almacen_id) DO NOTHING;
