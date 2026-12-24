package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Libro mayor de inventario (A2 RF-08). Cada recepción confirmada genera movimientos ENTRADA.
 * idempotency_key es UNIQUE para que un evento no se registre dos veces aunque
 * se reintente la solicitud (A2 RN-04).
 */
@Entity
@Table(name = "movimiento_inventario")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MovimientoInventario {

    /** Identificador surrogate autoincremental. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_movimiento")
    private Long id;

    /** Producto afectado. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Almacén del movimiento. Por defecto "Central". */
    @Column(name = "almacen_id", nullable = false, length = 40)
    @Builder.Default
    private String almacenId = "Central";

    /** Valores: APERTURA, ENTRADA, SALIDA, AJUSTE (chk_movimiento_tipo). */
    @Column(nullable = false, length = 12)
    private String tipo;

    /**
     * Positiva en ENTRADA y APERTURA, negativa en SALIDA, cualquier signo en AJUSTE.
     * chk_movimiento_cantidad prohíbe cero.
     */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal cantidad;

    /** Referencia textual al documento origen (recepción, ajuste, etc.). */
    @Column(name = "origen_ref", length = 100)
    private String origen;

    /**
     * Clave de idempotencia, formato "<referencia_externa>:<nro_det>" (A2 RN-04).
     * Una clave duplicada lanza {@link com.construmax.exception.ClaveReutilizadaException}.
     */
    @Column(name = "idempotency_key", nullable = false, unique = true, length = 64)
    private String idempotencyKey;

    /** Usuario que registró el movimiento. */
    /** Línea de recepción que originó la entrada (Fig. 14: LineaRecepcion 1 — 0..1 MovimientoInventario). */
    @Column(name = "id_recepcion", length = 40)
    private String idRecepcion;

    @Column(name = "nro_det")
    private Integer nroDet;

    @Column(length = 100)
    private String usuario;

    /** Observación libre (motivo de una salida, etc.). */
    @Column(length = 300)
    private String observacion;

    /** Fecha y hora del movimiento. */
    @Column(nullable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    @Builder.Default
    private OffsetDateTime fecha = OffsetDateTime.now();
}
