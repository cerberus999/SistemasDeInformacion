package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;

/**
 * Notificación de punto de pedido o anomalía (RF-09, RN-05).
 * Se emite al confirmar una recepción si algún SKU llega a su punto de pedido.
 * Estados: PENDIENTE, ATENDIDA, CERRADA, REABIERTA.
 */
@Entity
@Table(name = "alerta")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Alerta {

    /** Identificador surrogate. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Producto que disparó la alerta. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Almacén donde se detectó la condición. */
    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;

    /** Motivo de la alerta. */
    @Column(columnDefinition = "TEXT")
    private String motivo;

    /** Valores: PENDIENTE, ATENDIDA, CERRADA, REABIERTA (chk_alerta_estado). */
    @Column(length = 20, nullable = false)
    @Builder.Default
    private String estado = "PENDIENTE";

    /** Fecha y hora de generación de la alerta. */
    @Column(nullable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    @Builder.Default
    private OffsetDateTime fecha = OffsetDateTime.now();

    /** Usuario o rol que debe atender la alerta. */
    @Column(length = 100)
    private String destinatario;
}
