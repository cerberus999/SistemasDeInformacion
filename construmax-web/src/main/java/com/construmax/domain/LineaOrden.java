package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Ítem de una orden de compra.
 * A2 RN-02: recibida_acum no puede superar cantidad_pedida. RecepcionService toma un
 * lock PESSIMISTIC_WRITE sobre la línea para evitar actualizaciones perdidas.
 */
@Entity
@Table(name = "linea_orden")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineaOrden {

    /** Clave compuesta {@code (id_orden, nro_linea)}. */
    @EmbeddedId
    private LineaOrdenId id;

    /** insertable=false, updatable=false porque la FK ya está en la PK embebida. */
    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("idOrden")
    @JoinColumn(name = "id_orden", insertable = false, updatable = false)
    private OrdenCompra orden;

    /** Producto pedido (FK a producto). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Cantidad total solicitada al proveedor para este ítem. */
    @Column(name = "cantidad_pedida", nullable = false, precision = 12, scale = 3)
    private BigDecimal cantidadPedida;

    /** Suma de cantidades recibidas en recepciones confirmadas (A2 RN-02). */
    @Column(name = "recibida_acum", nullable = false, precision = 12, scale = 3)
    @Builder.Default
    private BigDecimal recibidaAcum = BigDecimal.ZERO;

    /** Precio acordado con el proveedor para esta línea (Fig. 14). */
    @Column(name = "precio_pactado", precision = 12, scale = 2)
    private BigDecimal precioPactado;
}
