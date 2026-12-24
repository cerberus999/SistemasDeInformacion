package com.construmax.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.*;

/**
 * Alerta de punto de pedido (A2 RF-12, RF-13, RN-06). Estados de la Fig. 7 del A4:
 * PENDIENTE, ASIGNADA, EN_ATENCION, ATENDIDA, CERRADA, REABIERTA.
 */
@Entity @Table(name = "alerta")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Alerta {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_alerta")
    private Long id;
    @Column(nullable = false, length = 20)
    private String sku;
    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;
    @Column(columnDefinition = "TEXT")
    private String motivo;
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String estado = "PENDIENTE";
    @Column(nullable = false, updatable = false)
    @org.hibernate.annotations.CreationTimestamp
    private OffsetDateTime fecha;
    @Column(length = 100)
    private String destinatario;
    @Column(precision = 12, scale = 3)
    private BigDecimal saldo;
    @Column(name = "punto_pedido", precision = 12, scale = 3)
    private BigDecimal puntoPedido;
    @Column(name = "fecha_asignacion")
    private OffsetDateTime fechaAsignacion;
    @Column(name = "fecha_inicio_atencion")
    private OffsetDateTime fechaInicioAtencion;
    @Column(name = "fecha_atencion")
    private OffsetDateTime fechaAtencion;
    @Column(name = "atendida_por", length = 100)
    private String atendidaPor;
    @Column(length = 300)
    private String evidencia;
    @Column(name = "fecha_cierre")
    private OffsetDateTime fechaCierre;
    @Column(name = "fecha_reapertura")
    private OffsetDateTime fechaReapertura;
}
