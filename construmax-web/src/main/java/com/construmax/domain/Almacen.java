package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

/** Lugar donde se guarda inventario. La existencia es por producto y almacén. */
@Entity
@Table(name = "almacen")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Almacen {

    @Id
    @Column(length = 40)
    private String id;

    @Column(nullable = false, length = 150)
    private String descripcion;

    /** ACTIVO o INACTIVO. Un almacén inactivo no recibe mercadería. */
    @Column(nullable = false, length = 20)
    @Builder.Default
    private String estado = "ACTIVO";
}
