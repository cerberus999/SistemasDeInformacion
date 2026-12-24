-- =====================================================================
-- V6 (A6): RF-08 exige registrar el usuario de cada movimiento y RF-11/RN-05
-- que el ajuste quede autorizado antes de modificar el saldo. Se agregan
-- ambas columnas al libro; los movimientos previos quedan con usuario
-- 'MIGRACION' para no dejar el campo vacío.
-- =====================================================================
ALTER TABLE movimiento_inventario ADD COLUMN IF NOT EXISTS usuario        VARCHAR(100);
ALTER TABLE movimiento_inventario ADD COLUMN IF NOT EXISTS autorizado_por VARCHAR(100);

UPDATE movimiento_inventario SET usuario = 'MIGRACION' WHERE usuario IS NULL;
ALTER TABLE movimiento_inventario ALTER COLUMN usuario SET NOT NULL;

-- Un AJUSTE sin autorización no puede quedar en el libro (RN-05).
ALTER TABLE movimiento_inventario
    ADD CONSTRAINT chk_movimiento_ajuste_autorizado
    CHECK (tipo <> 'AJUSTE' OR autorizado_por IS NOT NULL);

COMMENT ON COLUMN movimiento_inventario.usuario        IS 'Usuario que registró el movimiento (RF-08)';
COMMENT ON COLUMN movimiento_inventario.autorizado_por IS 'Quién autorizó el ajuste (RF-11, RN-05); obligatorio en AJUSTE';
