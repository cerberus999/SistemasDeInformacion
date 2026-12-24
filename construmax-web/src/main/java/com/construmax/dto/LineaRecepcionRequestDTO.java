package com.construmax.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

/**
 * Línea de una solicitud de recepción. Si viene de una orden se informan {@code idOrden}
 * y {@code nroLinea}; en una entrada sin orden ambos van en null.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineaRecepcionRequestDTO {

    /** SKU del producto a recibir; debe existir en {@code producto}. */
    @NotBlank(message = "El SKU del producto es obligatorio")
    private String sku;

    /** Orden de compra de origen; si se omite se usa la orden de la cabecera. Null en entradas sin orden. */
    private String idOrden;

    /** Línea dentro de la orden; requerida si {@code idOrden} no es null. */
    private Integer nroLinea;

    @com.fasterxml.jackson.annotation.JsonAlias("cantidad")
    @NotNull(message = "La cantidad recibida es obligatoria")
    @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor que cero")
    @Digits(integer = 9, fraction = 3, message = "Máximo 9 enteros y 3 decimales")
    private BigDecimal cantidadRecibida;

    /** Unidad declarada por el proveedor (opcional), para trazar conversiones. */
    private String unidad;
}
