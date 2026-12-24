package com.construmax.dto;

import lombok.*;

import java.math.BigDecimal;

/** Saldo de un producto en un almacén frente a su punto de pedido (A2 RF-09, A2 RN-06). */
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

    /** Cantidad física confirmada; se actualiza al confirmar recepciones (A2 RF-05). */
    private BigDecimal fisico;

    /** Cantidad comprometida por órdenes de salida. */
    private BigDecimal comprometidos;

    /** Saldo disponible: fisico - comprometidos. */
    private BigDecimal disponible;

    /** Punto de pedido del producto; con saldo (físico) <= puntoPedido hay alerta (A2 RN-06). */
    private BigDecimal puntoPedido;

    /** True si el disponible llegó o cayó por debajo del punto de pedido. */
    private boolean alertaReposicion;
    /** AGOTADO, BAJO_STOCK, NORMAL o SIN_PUNTO_CONFIGURADO. */
    private String estadoInventario;
}
