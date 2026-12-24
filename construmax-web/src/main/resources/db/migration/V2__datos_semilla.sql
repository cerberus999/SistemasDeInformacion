-- =====================================================================
-- V2: datos de prueba del A2 (eventos E01-E07) para el prototipo.
-- Estado inicial al comenzar el recorrido E03 del dossier A4:
--   P001 Cemento  : apertura 20, salida E01 -12  -> saldo 8   (PP 15)
--   P002 Varilla  : apertura 12                  -> saldo 12  (PP 8)
--   P003 Tubo PVC : apertura 30, salida E05 -14 -> saldo 16, 4 comprometidos -> disp. 12 (PP 18)
--   Las salidas E01 y E05 usan la misma clave que genera la API (SAL:<referencia>), de modo que
--   reenviar E05 se reconoce como duplicado (A2 RN-04 / RF-07).
--   Orden OC-E02  : L1 P001 x30 (recibida 0), L2 P003 x20 (recibida 0)
-- Tras confirmar REC-T01 (18 bolsas): saldo P001 = 26, pendiente = 12.
-- =====================================================================

INSERT INTO categoria (nombre, descripcion) VALUES
    ('Obra Gruesa', 'Cemento, acero y materiales estructurales'),
    ('Plomería',    'Tuberías y accesorios')
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO unidad_medida (nombre, abreviatura) VALUES
    ('bolsas', 'bol'),
    ('barras', 'bar'),
    ('tubos',  'tub')
ON CONFLICT (nombre) DO NOTHING;

INSERT INTO proveedor (razon_social, contacto, estado)
SELECT 'Proveedor Demo S.R.L.', 'compras@proveedor-demo.example', 'ACTIVO'
WHERE NOT EXISTS (SELECT 1 FROM proveedor WHERE razon_social = 'Proveedor Demo S.R.L.');

INSERT INTO producto (sku, nombre, id_categoria, id_unidad, punto_pedido, estado) VALUES
    ('P001', 'Cemento',   (SELECT id FROM categoria WHERE nombre = 'Obra Gruesa'),
                          (SELECT id FROM unidad_medida WHERE nombre = 'bolsas'), 15, 'ACTIVO'),
    ('P002', 'Varilla',   (SELECT id FROM categoria WHERE nombre = 'Obra Gruesa'),
                          (SELECT id FROM unidad_medida WHERE nombre = 'barras'),  8, 'ACTIVO'),
    ('P003', 'Tubo PVC',  (SELECT id FROM categoria WHERE nombre = 'Plomería'),
                          (SELECT id FROM unidad_medida WHERE nombre = 'tubos'),  18, 'ACTIVO')
ON CONFLICT (sku) DO NOTHING;

-- Libro de movimientos (fuente de verdad del saldo)
INSERT INTO movimiento_inventario (sku, almacen_id, tipo, cantidad, origen, idempotency_key) VALUES
    ('P001', 'Central', 'APERTURA', 20, 'A2-APERTURA', 'APERTURA:P001'),
    ('P001', 'Central', 'SALIDA',   12, 'SALIDA:E01',  'SAL:E01'),
    ('P002', 'Central', 'APERTURA', 12, 'A2-APERTURA', 'APERTURA:P002'),
    ('P003', 'Central', 'APERTURA', 30, 'A2-APERTURA', 'APERTURA:P003'),
    ('P003', 'Central', 'SALIDA',   14, 'SALIDA:E05',  'SAL:E05')
ON CONFLICT (idempotency_key) DO NOTHING;

-- Saldo registrado (coincide con la suma del libro)
INSERT INTO existencia (sku, almacen_id, fisico, comprometidos) VALUES
    ('P001', 'Central',  8, 0),
    ('P002', 'Central', 12, 0),
    ('P003', 'Central', 16, 4)
ON CONFLICT (sku, almacen_id) DO NOTHING;

INSERT INTO orden_compra (id, id_proveedor, estado)
SELECT 'OC-E02', (SELECT id FROM proveedor WHERE razon_social = 'Proveedor Demo S.R.L.'), 'APROBADA'
WHERE NOT EXISTS (SELECT 1 FROM orden_compra WHERE id = 'OC-E02');

INSERT INTO linea_orden (id_orden, nro_linea, sku, cantidad_pedida, recibida_acum) VALUES
    ('OC-E02', 1, 'P001', 30, 0),
    ('OC-E02', 2, 'P003', 20, 0)
ON CONFLICT (id_orden, nro_linea) DO NOTHING;
