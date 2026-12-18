package com.construmax.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Almacén para los selectores de la interfaz. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AlmacenDTO {
    private String id;
    private String descripcion;
    private String estado;
}
