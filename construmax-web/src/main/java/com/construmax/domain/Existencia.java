package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/**
 * Saldo de inventario por producto y almacén (A2 RF-09).
 * fisico se actualiza al confirmar recepciones; disponible = fisico - comprometidos.
 * {@link com.construmax.service.ExistenciaService#reconstruirSaldoDesdeMovimientos}
 * recalcula fisico desde los movimientos si hay inconsistencia.
 */
@Entity
@Table(name = "existencia")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Existencia {

    /** Clave compuesta {@code (sku, almacen_id)}. */
    @EmbeddedId
    private ExistenciaId id;

    /** insertable=false, updatable=false porque sku está en la PK embebida. */
    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("sku")
    @JoinColumn(name = "sku", insertable = false, updatable = false)
    private Producto producto;

    /** Cantidad física confirmada. No puede ser negativa (constraint en DDL). */
    @Column(nullable = false, precision = 12, scale = 3)
    @Builder.Default
    private BigDecimal fisico = BigDecimal.ZERO;

    /** Cantidad comprometida por órdenes pendientes. No puede ser negativa. */
    @Column(nullable = false, precision = 12, scale = 3)
    @Builder.Default
    private BigDecimal comprometidos = BigDecimal.ZERO;

    /** Disponible que escala a alerta crítica (A4 §5.1, Fig. 15). NULL = no configurado. */
    @Column(name = "umbral_critico", precision = 12, scale = 3)
    private BigDecimal umbralCritico;

    /** Momento del último cambio del saldo (lo mantiene un trigger de la base). */
    @Column(nullable = false, insertable = false, updatable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    private java.time.OffsetDateTime corte;

    /** Saldo disponible para nuevas órdenes: fisico - comprometidos. */
    public BigDecimal getDisponible() {
        return fisico.subtract(comprometidos);
    }
}
