package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Vínculo producto-proveedor con precio pactado y plazo de entrega.
 * El plazo alimenta parametro_reposicion.lead_time_dias.
 */
@Entity
@Table(name = "producto_proveedor")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductoProveedor {

    /** Clave compuesta (id_producto, id_proveedor). */
    @EmbeddedId
    private ProductoProveedorId id;

    /** insertable=false, updatable=false porque id_producto está en la PK embebida. */
    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("idProducto")
    @JoinColumn(name = "id_producto", insertable = false, updatable = false)
    private Producto producto;

    /** insertable=false, updatable=false porque id_proveedor está en la PK embebida. */
    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("idProveedor")
    @JoinColumn(name = "id_proveedor", insertable = false, updatable = false)
    private Proveedor proveedor;

    /** Precio unitario pactado con este proveedor para este producto. */
    @Column(name = "precio_unitario", precision = 12, scale = 2)
    private BigDecimal precioUnitario;

    /** Plazo de entrega en días hábiles. */
    @Column(name = "plazo_dias")
    private Integer plazoDias;

    @Column(name = "cantidad_minima", precision = 12, scale = 3)
    private BigDecimal cantidadMinima;

    @Column(length = 300)
    private String observaciones;
}
