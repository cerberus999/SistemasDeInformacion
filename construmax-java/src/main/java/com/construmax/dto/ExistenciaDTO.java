package com.construmax.dto;

import lombok.*;

import java.math.BigDecimal;

/** Saldo de un producto en un almacén frente a su punto de pedido (RF-07, RN-06). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExistenciaDTO {

    /** SKU del producto consultado. */
    private String sku;

    /** Nombre del producto. */
    private String nombreProducto;

    /** Almacén al que corresponde el saldo. */
    private String almacenId;

    /** Cantidad física confirmada; se actualiza al confirmar recepciones (RF-05). */
    private BigDecimal fisico;

    /** Cantidad comprometida por órdenes de salida. */
    private BigDecimal comprometidos;

    /** Saldo disponible: fisico - comprometidos. */
    private BigDecimal disponible;

    /** Punto de pedido del producto; con físico <= puntoPedido hay alerta (RN-06). */
    private BigDecimal puntoPedido;

    /** Unidad de medida base del producto. */
    private String unidad;

    /** True si el físico llegó o cayó por debajo del punto de pedido (misma regla que el motor). */
    private boolean alertaReposicion;
}
