package com.construmax.dto;

import java.time.OffsetDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Cabecera de orden de compra con sus líneas, para el buscador de orden en recepción. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrdenDTO {
    private String id;
    private String proveedor;
    private String estado;
    private OffsetDateTime fecha;
    private List<LineaOrdenDTO> lineas;
}
