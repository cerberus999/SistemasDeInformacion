package com.construmax.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Línea de una orden de compra. El pendiente (cantidadPedida - recibidaAcum) se calcula
 * en el servidor y no se almacena.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineaOrdenDTO {
    private Integer nroLinea;
    private String sku;
    private String producto;
    private String unidad;
    private BigDecimal cantidadPedida;
    private BigDecimal recibidaAcum;
    private BigDecimal pendiente;
}
