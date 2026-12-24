package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Acuse de recibo físico de mercadería (A2 RF-05).
 * referencia_externa (remito del proveedor) es la clave de idempotencia externa;
 * el servicio la consulta antes de insertar (A2 RN-04).
 * Puede no tener orden asociada (id_orden = NULL).
 */
@Entity
@Table(name = "recepcion")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Recepcion {

    /** Identificador generado por el servicio (p. ej. REC-yyyyMMdd-UUID_corto). */
    @Id
    @Column(name = "id_recepcion", length = 40)
    private String id;

    /** Número de remito del proveedor. UNIQUE en base de datos; detecta reenvíos (A2 RN-04). */
    @Column(name = "referencia_externa", nullable = false, unique = true, length = 40)
    private String referenciaExterna;

    /** Orden de compra asociada; puede ser null. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_orden")
    private OrdenCompra orden;

    /** Fecha y hora de confirmación. */
    @Column(nullable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    @Builder.Default
    private OffsetDateTime fecha = OffsetDateTime.now();

    /** Nombre del usuario o sistema que registró la recepción. */
    @Column(nullable = false, length = 100)
    private String usuario;

    /** CONFIRMADA en la operación normal, ANULADA si se revierte. */
    @Column(length = 20, nullable = false)
    @Builder.Default
    private String estado = "CONFIRMADA";

    /** Líneas de detalle; se persisten en cascada con la cabecera. */
    @OneToMany(mappedBy = "recepcion", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<LineaRecepcion> lineas = new ArrayList<>();
}
