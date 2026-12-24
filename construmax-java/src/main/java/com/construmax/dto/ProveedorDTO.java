package com.construmax.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ProveedorDTO {
    private Integer id;
    private String razonSocial;
    private String contacto;
    private String estado;
}
