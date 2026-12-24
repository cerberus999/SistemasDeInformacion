-- Parámetros de reposición para demo A5 (alineados al caso P003/Central del A4 §5.2)
-- Fuente: A4 §5.4 (parámetros sintéticos marcados como pendientes de validar).

INSERT INTO parametro_reposicion (sku, demanda_diaria, lead_time_dias, stock_seguridad, revision_dias, minimo, multiplo, vigente_desde)
SELECT 'P003', 2.000, 6, 6.000, 3, 10.000, 5.000, DATE '2026-12-11'
WHERE NOT EXISTS (SELECT 1 FROM parametro_reposicion WHERE sku='P003');

-- Parámetros de referencia para P001 (demo secundaria)
INSERT INTO parametro_reposicion (sku, demanda_diaria, lead_time_dias, stock_seguridad, revision_dias, minimo, multiplo, vigente_desde)
SELECT 'P001', 1.500, 5, 5.000, 7, 10.000, 5.000, DATE '2026-12-11'
WHERE NOT EXISTS (SELECT 1 FROM parametro_reposicion WHERE sku='P001');

-- P002
INSERT INTO parametro_reposicion (sku, demanda_diaria, lead_time_dias, stock_seguridad, revision_dias, minimo, multiplo, vigente_desde)
SELECT 'P002', 1.000, 4, 4.000, 7, 5.000, 5.000, DATE '2026-12-11'
WHERE NOT EXISTS (SELECT 1 FROM parametro_reposicion WHERE sku='P002');
