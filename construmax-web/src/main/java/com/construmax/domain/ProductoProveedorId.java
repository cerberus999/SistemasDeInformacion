package com.construmax.domain;

import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

/** Clave compuesta de {@link ProductoProveedor}: (id_producto, id_proveedor). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ProductoProveedorId implements Serializable {

    /** SKU del producto. */
    private String idProducto;

    /** Identificador numérico del proveedor. */
    private Integer idProveedor;
}
