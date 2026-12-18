package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Parámetros del modelo de reposición (RF-10, RN-06).
 * punto_pedido = demanda_diaria * lead_time_dias + stock_seguridad
 * stock_max = punto_pedido + demanda_diaria * revision_dias
 * cantidad_sugerida = CEIL(brecha / multiplo) * multiplo
 * Vigente es el registro con vigente_desde más reciente.
 */
@Entity
@Table(name = "parametro_reposicion")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParametroReposicion {

    /** Identificador surrogate autoincremental. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Producto al que aplican los parámetros. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Demanda diaria promedio en unidades del producto. */
    @Column(name = "demanda_diaria", precision = 12, scale = 3)
    private BigDecimal demandaDiaria;

    /** Tiempo de reabastecimiento del proveedor en días. */
    @Column(name = "lead_time_dias")
    private Integer leadTimeDias;

    /** Reserva para absorber variabilidad de demanda o entrega. */
    @Column(name = "stock_seguridad", precision = 12, scale = 3)
    private BigDecimal stockSeguridad;

    /** Intervalo de revisión en días (para modelos de revisión periódica). */
    @Column(name = "revision_dias")
    private Integer revisionDias;

    /** Cantidad mínima de pedido impuesta por el proveedor. */
    @Column(precision = 12, scale = 3)
    private BigDecimal minimo;

    /**
     * Se pide de a este múltiplo (p. ej. 12 si el empaque es una docena).
     * La cantidad sugerida se redondea hacia arriba.
     */
    @Column(precision = 12, scale = 3)
    private BigDecimal multiplo;

    /** Fecha desde la cual estos parámetros están vigentes. */
    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDe;
}
