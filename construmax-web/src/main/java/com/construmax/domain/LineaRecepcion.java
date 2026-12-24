package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Detalle de artículo recibido (A2 RF-05). Se vincula opcionalmente a una
 * {@link LineaOrden}; sin orden asociada, esos campos quedan en NULL.
 * La unidad es la declarada por el proveedor y puede diferir de la base del producto.
 */
@Entity
@Table(name = "linea_recepcion")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineaRecepcion {

    /** Clave compuesta {@code (id_recepcion, nro_det)}. */
    @EmbeddedId
    private LineaRecepcionId id;

    /** insertable=false, updatable=false porque id_recepcion está en la PK embebida. */
    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("idRecepcion")
    @JoinColumn(name = "id_recepcion", insertable = false, updatable = false)
    private Recepcion recepcion;

    /** Orden de compra origen (nullable). Solo se persiste id_orden. */
    @Column(name = "id_orden", length = 40)
    private String idOrden;

    /** Número de línea dentro de la orden de compra (nullable). */
    @Column(name = "nro_linea")
    private Integer nroLinea;

    /** Producto recibido (FK a producto). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Cantidad efectivamente recibida en esta línea de detalle. */
    @Column(name = "cantidad_recibida", nullable = false, precision = 12, scale = 3)
    private BigDecimal cantidadRecibida;

    /** Unidad declarada por el proveedor en el remito. */
    @Column(length = 50)
    private String unidad;
}
