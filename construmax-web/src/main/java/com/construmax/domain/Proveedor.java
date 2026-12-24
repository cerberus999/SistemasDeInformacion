package com.construmax.domain;

import jakarta.persistence.*;
import lombok.*;

/** Empresa o persona que abastece productos. El estado permite inhabilitarla sin borrarla. */
@Entity
@Table(name = "proveedor")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Proveedor {

    /** Identificador surrogate generado por secuencia. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_proveedor")
    private Integer id;

    /** Razón social o nombre comercial del proveedor. */
    @Column(name = "razon_social", nullable = false, length = 200)
    private String razonSocial;

    /** Nombre/teléfono/e-mail de contacto principal. */
    @Column(length = 100)
    private String contacto;

    /** ACTIVO o INACTIVO. Solo los activos pueden usarse en nuevas órdenes. */
    @Column(length = 20, nullable = false)
    @Builder.Default
    private String estado = "ACTIVO";

    /** Identificador fiscal (RUC/NIT): A2 RF-03. */
    @Column(name = "documento_fiscal", length = 30)
    private String documentoFiscal;
    @Column(length = 30)
    private String telefono;
    @Column(length = 120)
    private String email;
    @Column(length = 200)
    private String direccion;
    @Column(name = "condiciones_pago", length = 200)
    private String condicionesPago;
    @Column(name = "condiciones_suministro", length = 300)
    private String condicionesSuministro;
}
