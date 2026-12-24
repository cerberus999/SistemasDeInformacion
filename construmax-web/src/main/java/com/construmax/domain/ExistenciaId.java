package com.construmax.domain;

import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Clave compuesta de {@link Existencia}: (sku, almacen_id). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ExistenciaId implements Serializable {

    /** SKU del producto. */
    private String sku;

    /** Identificador del almacén (p. ej. {@code "Central"}). */
    private String almacenId;
}
