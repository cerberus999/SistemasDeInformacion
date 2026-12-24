package com.construmax.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.*;

/** Registro de operaciones con actor, fecha, estado anterior y nuevo y referencia (A2 RC-01). */
@Entity @Table(name = "bitacora")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Bitacora {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    @org.hibernate.annotations.CreationTimestamp
    private OffsetDateTime fecha;
    @Column(nullable = false, length = 100)
    private String usuario;
    @Column(nullable = false, length = 60)
    private String accion;
    @Column(length = 40)
    private String entidad;
    @Column(name = "entidad_id", length = 80)
    private String entidadId;
    @Column(name = "estado_anterior", columnDefinition = "TEXT")
    private String estadoAnterior;
    @Column(name = "estado_nuevo", columnDefinition = "TEXT")
    private String estadoNuevo;
    @Column(length = 80)
    private String referencia;
    @Column(columnDefinition = "TEXT")
    private String detalle;
}
