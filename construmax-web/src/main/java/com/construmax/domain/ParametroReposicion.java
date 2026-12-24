package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Parámetros de la política de reposición (A2 RF-14/RF-15; A4 §5.2):
 * s = d·L + SS; S = d·(L+R) + SS; Q = ceil(max(brecha, mínimo)/múltiplo)·múltiplo.
 * Vigente es el registro del producto y almacén con vigente_desde más reciente que no supere el corte.
 */
@Entity
@Table(name = "parametro_reposicion")
@IdClass(ParametroReposicionId.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParametroReposicion {

    /** Producto al que aplican los parámetros. */
    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sku", nullable = false)
    private Producto producto;

    /** Almacén al que aplican (A4 §5.3: parametrosVigentes(sku, almacen, corte)). */
    @Id
    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;

    /** Fecha desde la cual estos parámetros están vigentes. */
    @Id
    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDe;

    /** Demanda diaria promedio d. */
    @Column(name = "demanda_diaria", precision = 12, scale = 3)
    private BigDecimal demandaDiaria;

    /** Plazo de reabastecimiento L en días. */
    @Column(name = "lead_time_dias")
    private Integer leadTimeDias;

    /** Stock de seguridad SS. */
    @Column(name = "stock_seguridad", precision = 12, scale = 3)
    private BigDecimal stockSeguridad;

    /** Período de revisión R en días. */
    @Column(name = "revision_dias")
    private Integer revisionDias;

    /** Cantidad mínima de compra. */
    @Column(precision = 12, scale = 3)
    private BigDecimal minimo;

    /** Múltiplo de compra (la cantidad se redondea hacia arriba a este múltiplo). */
    @Column(precision = 12, scale = 3)
    private BigDecimal multiplo;
}
