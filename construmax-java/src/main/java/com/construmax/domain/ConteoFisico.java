package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Resultado de un inventario cíclico o spot (RF-08).
 * El estado permite aprobar el conteo antes de generar el movimiento de ajuste.
 */
@Entity
@Table(name = "conteo_fisico")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConteoFisico {

    /** Identificador surrogate autoincremental. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Producto contado. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Almacén donde se hizo el conteo. */
    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;

    /** Cantidad contada físicamente en el almacén. */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal contado;

    /** diferencia = contado - fisico_sistema, calculada antes de guardar. */
    @Column(precision = 12, scale = 3)
    private BigDecimal diferencia;

    /** Valores: PENDIENTE, APROBADO, RECHAZADO. */
    @Column(length = 20, nullable = false)
    @Builder.Default
    private String estado = "PENDIENTE";

    /** Fecha y hora en que se realizó el conteo. */
    @Column(nullable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    @Builder.Default
    private OffsetDateTime fecha = OffsetDateTime.now();
}
