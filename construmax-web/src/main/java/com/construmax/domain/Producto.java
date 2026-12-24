package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Artículo de inventario (A2 RF-01). El SKU es la clave natural.
 * punto_pedido se compara contra existencia.fisico para disparar alertas (A2 RN-06).
 */
@Entity
@Table(name = "producto")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Producto {

    /** Clave natural de hasta 20 caracteres; se usa como PK para simplificar referencias. */
    @Id
    @Column(name = "sku", length = 20)
    private String sku;

    /** Nombre comercial del producto. */
    @Column(nullable = false, length = 150)
    private String nombre;

    /** Categoría del producto. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_categoria")
    private Categoria categoria;

    /** Unidad de medida base. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_unidad")
    private UnidadMedida unidadMedida;

    /** Existencia física que, al alcanzarse a la baja, genera una alerta (A2 RN-06). */
    @Column(name = "punto_pedido", nullable = false, precision = 12, scale = 3)
    @Builder.Default
    private BigDecimal puntoPedido = BigDecimal.ZERO;

    /** ACTIVO o INACTIVO (chk_producto_estado). Solo los activos pueden recibirse o moverse. */
    @Column(length = 20, nullable = false)
    @Builder.Default
    private String estado = "ACTIVO";

    @Column(length = 500)
    private String descripcion;

    @Column(nullable = false, updatable = false)
    @org.hibernate.annotations.CreationTimestamp
    private java.time.OffsetDateTime creado;
}
