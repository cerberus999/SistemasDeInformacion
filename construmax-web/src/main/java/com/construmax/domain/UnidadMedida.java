package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

/**
 * Unidad de medida. Cada producto tiene una base; las líneas de recepción
 * pueden registrar la unidad declarada por el proveedor (p. ej. CAJA vs. UNIDAD).
 */
@Entity
@Table(name = "unidad_medida")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UnidadMedida {

    /** Identificador surrogate. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_unidad")
    private Integer id;

    /** Nombre completo (p. ej. "Kilogramo"). UNIQUE en base de datos. */
    @Column(nullable = false, unique = true, length = 50)
    private String nombre;

    /** Abreviatura usada en etiquetas y reportes (p. ej. "kg"). */
    @Column(nullable = false, length = 10)
    private String abreviatura;
}
