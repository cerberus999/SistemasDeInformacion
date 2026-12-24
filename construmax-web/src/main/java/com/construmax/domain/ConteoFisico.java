package com.construmax.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.*;

/** Conteo físico: la diferencia queda en revisión hasta que Administración la autoriza (A2 RF-10, RF-11, RN-05). */
@Entity @Table(name = "conteo_fisico")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ConteoFisico {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_conteo")
    private Long id;
    @Column(nullable = false, length = 20)
    private String sku;
    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal contado;
    @Column(name = "saldo_registrado", nullable = false, precision = 12, scale = 3)
    private BigDecimal saldoRegistrado;
    /** contado - saldo_registrado (A4 §3.7). */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal diferencia;
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String estado = "PENDIENTE";
    @Column(nullable = false, updatable = false)
    @org.hibernate.annotations.CreationTimestamp
    private OffsetDateTime fecha;
    @Column(length = 300)
    private String observacion;
    @Column(length = 100)
    private String usuario;
    @Column(name = "resuelto_por", length = 100)
    private String resueltoPor;
    @Column(name = "fecha_resolucion")
    private OffsetDateTime fechaResolucion;
    @Column(name = "nota_resolucion", length = 300)
    private String notaResolucion;
}
