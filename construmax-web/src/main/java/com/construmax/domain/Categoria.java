package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

/** Clasificación de productos. Cada producto tiene una sola categoría. */
@Entity
@Table(name = "categoria")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Categoria {

    /** Identificador surrogate generado por la secuencia de PostgreSQL. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_categoria")
    private Integer id;

    /** Nombre único (uq_categoria_nombre). */
    @Column(nullable = false, unique = true, length = 100)
    private String nombre;

    /** Descripción opcional de la categoría. */
    @Column(columnDefinition = "TEXT")
    private String descripcion;
}
