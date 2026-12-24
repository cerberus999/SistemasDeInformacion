package com.construmax.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.*;

/** Consulta al asistente con su resultado, fuente y corte (clase ConsultaAsistente del A3). */
@Entity @Table(name = "consulta_asistente")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ConsultaAsistente {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_consulta")
    private Long id;
    @Column(nullable = false, updatable = false)
    @org.hibernate.annotations.CreationTimestamp
    private OffsetDateTime fecha;
    @Column(nullable = false, length = 100)
    private String usuario;
    @Column(nullable = false, length = 500)
    private String pregunta;
    @Column(nullable = false, length = 30)
    private String intencion;
    @Column(nullable = false, length = 20)
    private String resultado;
    @Column(length = 20)
    private String sku;
    @Column(name = "almacen_id", length = 40)
    private String almacenId;
    @Column(length = 200)
    private String fuente;
    @Column(nullable = false)
    private OffsetDateTime corte;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String respuesta;
}
