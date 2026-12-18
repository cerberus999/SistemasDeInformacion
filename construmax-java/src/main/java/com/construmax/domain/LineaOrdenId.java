package com.construmax.domain;

import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Clave compuesta de {@link LineaOrden}: (id_orden, nro_linea). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class LineaOrdenId implements Serializable {

    /** Identificador de la orden de compra padre. */
    private String idOrden;

    /** Número de línea secuencial dentro de la orden (1-based). */
    private Integer nroLinea;
}
