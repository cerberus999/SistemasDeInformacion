-- =====================================================================
-- V3: órdenes adicionales para demostrar el listado y los distintos estados.
--   OC-E03  APROBADA  2 líneas pendientes (P002 x40, P003 x10)
--   OC-E04  BORRADOR  aún no se puede recibir (la interfaz lo bloquea)
--   OC-E05  CERRADA   línea ya recibida completa (pendiente 0)
-- OC-E02 viene de V2 (P001 x30, P003 x20).
-- =====================================================================

INSERT INTO orden_compra (id, id_proveedor, fecha, estado)
SELECT v.id,
       (SELECT id FROM proveedor WHERE razon_social = 'Proveedor Demo S.R.L.'),
       NOW() - v.antiguedad,
       v.estado
FROM (VALUES
        ('OC-E03', INTERVAL '1 day',  'APROBADA'),
        ('OC-E04', INTERVAL '2 hours','BORRADOR'),
        ('OC-E05', INTERVAL '5 days', 'CERRADA')
     ) AS v(id, antiguedad, estado)
WHERE NOT EXISTS (SELECT 1 FROM orden_compra o WHERE o.id = v.id);

INSERT INTO linea_orden (id_orden, nro_linea, sku, cantidad_pedida, recibida_acum) VALUES
    ('OC-E03', 1, 'P002', 40, 0),
    ('OC-E03', 2, 'P003', 10, 0),
    ('OC-E04', 1, 'P001', 50, 0),
    ('OC-E05', 1, 'P002', 20, 20)
ON CONFLICT (id_orden, nro_linea) DO NOTHING;
