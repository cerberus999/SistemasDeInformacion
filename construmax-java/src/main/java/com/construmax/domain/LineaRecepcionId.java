package com.construmax.domain;

import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Clave compuesta de {@link LineaRecepcion}: (id_recepcion, nro_det). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class LineaRecepcionId implements Serializable {

    /** Identificador de la recepción padre. */
    private String idRecepcion;

    /** Número de detalle dentro de la recepción (1-based). */
    private Integer nroDet;
}
