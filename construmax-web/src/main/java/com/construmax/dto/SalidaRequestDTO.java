package com.construmax.dto;

import java.math.BigDecimal;

/** Salida de inventario. {@code referencia} es la clave de idempotencia del movimiento. */
public record SalidaRequestDTO(String sku, String almacenId, BigDecimal cantidad, String referencia, String observacion) { }
