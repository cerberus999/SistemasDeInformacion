package com.construmax.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Producto del catálogo con su categoría, unidad y estado (RF-01). */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProductoDTO {
    private String sku;
    private String nombre;
    private Integer idCategoria;
    private String categoria;
    private Integer idUnidad;
    private String unidad;
    private BigDecimal puntoPedido;
    private String estado;
}
