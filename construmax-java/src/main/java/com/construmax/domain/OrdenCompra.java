package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Cabecera de una orden emitida a un proveedor (RF-04).
 * Una orden APROBADA puede recibirse en varias recepciones parciales.
 * Estados: BORRADOR, APROBADA, RECIBIDA, CERRADA, o ANULADA.
 */
@Entity
@Table(name = "orden_compra")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrdenCompra {

    /** Identificador legible generado externamente (p. ej. OC-2024-00123). */
    @Id
    @Column(length = 40)
    private String id;

    /** Proveedor al que se emite la orden. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_proveedor", nullable = false)
    private Proveedor proveedor;

    /** Fecha y hora de creación con zona horaria. */
    @Column(nullable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    @Builder.Default
    private OffsetDateTime fecha = OffsetDateTime.now();

    /** Estado del ciclo de vida (chk_orden_estado). */
    @Column(length = 20, nullable = false)
    @Builder.Default
    private String estado = "APROBADA";

    /** Líneas de detalle; orphanRemoval elimina las líneas al borrar la orden. */
    @OneToMany(mappedBy = "orden", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<LineaOrden> lineas = new ArrayList<>();
}
