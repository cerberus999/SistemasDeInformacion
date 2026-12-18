package com.construmax.dto;

import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Fila del listado de órdenes de compra (selector de orden en la pantalla de recepción).
 * El detalle de líneas y pendientes se pide aparte con {@code GET /api/ordenes/{id}}.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrdenResumenDTO {
    private String id;
    private String proveedor;
    private String estado;
    private OffsetDateTime fecha;
    /** Cantidad de líneas de la orden. */
    private int lineasTotal;
    /** Líneas que todavía tienen pendiente por recibir (pedida - recibida > 0). */
    private int lineasPendientes;
}
