package com.construmax.dto;

import java.math.BigDecimal;

/** Alta/edición de producto. El código (sku) solo se usa al crear; la validación detallada la hace el servicio. */
public record ProductoRequestDTO(String sku, String nombre, String descripcion, Integer idCategoria,
                                 Integer idUnidad, BigDecimal puntoPedido, String estado) { }
