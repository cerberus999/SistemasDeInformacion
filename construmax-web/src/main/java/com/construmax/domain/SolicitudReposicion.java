package com.construmax.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.*;

/** Solicitud de reposición: queda EN_REVISION mientras falten datos críticos (A2 RF-15). */
@Entity @Table(name = "solicitud_reposicion")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class SolicitudReposicion {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 20)
    private String sku;
    @Column(name = "almacen_id", nullable = false, length = 40)
    private String almacenId;
    @Column(name = "id_proveedor")
    private Integer idProveedor;
    @Column(precision = 12, scale = 3)
    private BigDecimal cantidad;
    @Column(name = "cantidad_sugerida", precision = 12, scale = 3)
    private BigDecimal cantidadSugerida;
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String estado = "EN_REVISION";
    @Column(length = 300)
    private String nota;
    @Column(name = "creada_por", nullable = false, length = 100)
    private String creadaPor;
    @Column(nullable = false, updatable = false)
    @org.hibernate.annotations.CreationTimestamp
    private OffsetDateTime fecha;
    @Column(name = "confirmada_por", length = 100)
    private String confirmadaPor;
    @Column(name = "fecha_confirmacion")
    private OffsetDateTime fechaConfirmacion;
    @Column(name = "id_orden", length = 40)
    private String idOrden;
}
