package com.construmax.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Datos mínimos de un producto activo para selectores de la interfaz (A2 RF-01). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductoResumenDTO {
    private String sku;
    private String nombre;
    private String unidad;
    private BigDecimal puntoPedido;
}
