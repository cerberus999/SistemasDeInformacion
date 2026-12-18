package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Resultado del cálculo de cantidad a reponer (RF-11, RN-06).
 * Cada cálculo crea un registro nuevo con la marca de tiempo corte, como histórico.
 * brecha = max(0, stock_minimo - fisico)
 * cantidad_sugerida = CEIL(brecha / multiplo) * multiplo
 */
@Entity
@Table(name = "sugerencia_reposicion")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SugerenciaReposicion {

    /** Identificador surrogate autoincremental. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Producto para el que se calcula la sugerencia. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Punto de pedido calculado a la fecha del corte. */
    @Column(name = "punto_pedido", precision = 12, scale = 3)
    private BigDecimal puntoPedido;

    /** Stock mínimo (= punto de pedido en muchos modelos). */
    @Column(name = "stock_minimo", precision = 12, scale = 3)
    private BigDecimal stockMinimo;

    /** Stock máximo objetivo. */
    @Column(name = "stock_maximo", precision = 12, scale = 3)
    private BigDecimal stockMaximo;

    /** Brecha entre stock mínimo y existencia física; 0 si la existencia supera el mínimo. */
    @Column(precision = 12, scale = 3)
    private BigDecimal brecha;

    /** Cantidad a ordenar, ajustada al múltiplo de compra. */
    @Column(name = "cantidad_sugerida", precision = 12, scale = 3)
    private BigDecimal cantidadSugerida;

    /** Momento en que se ejecutó el cálculo. */
    @Column(nullable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    @Builder.Default
    private OffsetDateTime corte = OffsetDateTime.now();
}
