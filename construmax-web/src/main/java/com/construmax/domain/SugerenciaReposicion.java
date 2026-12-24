package com.construmax.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.*;

/**
 * Fotografía de una decisión del motor de reposición (A4 §3.6 y Fig. 15). Conserva P, s, S, brecha,
 * Q, corte y faltantes para que Compras verifique la sugerencia aunque luego cambien los parámetros.
 */
@Entity
@Table(name = "sugerencia_reposicion")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SugerenciaReposicion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_sugerencia")
    private Long id;

    @Column(nullable = false, length = 20)
    private String sku;

    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;

    /** Alerta abierta del mismo producto y almacén al momento del cálculo (opcional). */
    @Column(name = "id_alerta")
    private Long idAlerta;

    @Column(name = "posicion_p", precision = 12, scale = 3)
    private BigDecimal posicionP;

    @Column(name = "punto_s", precision = 12, scale = 3)
    private BigDecimal puntoS;

    @Column(name = "objetivo_s", precision = 12, scale = 3)
    private BigDecimal objetivoS;

    @Column(precision = 12, scale = 3)
    private BigDecimal brecha;

    @Column(name = "cantidad_sugerida", precision = 12, scale = 3)
    private BigDecimal cantidadSugerida;

    @Column(length = 50)
    private String unidad;

    @Column(nullable = false, length = 30)
    private String decision;

    /** Datos faltantes o inválidos que impidieron calcular Q. */
    @Column(columnDefinition = "TEXT")
    private String faltante;

    @Column(nullable = false)
    private OffsetDateTime corte;

    @Column(name = "snapshot_id", nullable = false, length = 100)
    private String snapshotId;

    @Column(name = "con_overrides", nullable = false)
    private boolean conOverrides;

    @Column(length = 100)
    private String usuario;

    @Column(nullable = false, insertable = false, updatable = false, columnDefinition = "TIMESTAMPTZ DEFAULT NOW()")
    private OffsetDateTime registrada;
}
